package com.example.sossafe.location

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.core.contract.LocationSample
import com.example.sossafe.core.contract.PermissionGate
import com.example.sossafe.data.remote.SosLocationDto
import com.example.sossafe.sos.formatUtcIsoNow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Bản ghi sự đồng ý chia sẻ vị trí của người dùng (quyền riêng tư bắt buộc).
 */
data class LocationSharingConsent(
    val granted: Boolean = false,
    val consentAtIso: String? = null,
    val revokedAtIso: String? = null,
)

/**
 * Trạng thái định vị và chia sẻ vị trí thời gian thực dùng chung giữa
 * [SosLocationService], [com.example.sossafe.sos.SosViewModel], `MapScreen` và `SentScreen`.
 */
data class LiveLocationUiState(
    val isServiceRunning: Boolean = false,
    val isSharingActive: Boolean = false,
    val activeEventId: String? = null,
    val isTestMode: Boolean = false,
    val consent: LocationSharingConsent = LocationSharingConsent(),
    val currentLocation: TrackedLocation? = null,
    val trail: List<TrackedLocation> = emptyList(),
    val address: String? = null,
    val batteryPercent: Int? = null,
    val lastUpdatedEpochMs: Long? = null,
    val permissionLevel: LocationPermissionLevel = LocationPermissionLevel.NONE,
    val isGpsEnabled: Boolean = true,
    val statusNotice: String? = null,
) {
    fun toInitialSosLocationDto(): SosLocationDto? {
        val loc = currentLocation ?: return null
        return SosLocationDto(
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyMeters = loc.accuracyMeters,
            address = address,
            batteryPercent = batteryPercent,
            recordedAt = formatUtcIsoNow(loc.recordedAtEpochMs),
        )
    }
}

/**
 * Bộ gom lô vị trí thuần Kotlin (dễ viết unit test): xả lô lên server khi đủ [maxBatchSize] mẫu
 * HOẶC đã quá [maxIntervalMs] kể từ lần gửi trước để tiết kiệm pin và dung lượng mạng.
 */
class LocationBatchAccumulator(
    private val maxBatchSize: Int = 3,
    private val maxIntervalMs: Long = 15_000L,
) {
    private val buffer = mutableListOf<LocationSample>()
    private var firstSampleTimeMs: Long? = null

    fun add(sample: LocationSample, nowMs: Long): List<LocationSample>? {
        if (buffer.isEmpty()) {
            firstSampleTimeMs = nowMs
        }
        buffer += sample
        val elapsed = nowMs - (firstSampleTimeMs ?: nowMs)
        return if (buffer.size >= maxBatchSize || elapsed >= maxIntervalMs) {
            drain()
        } else {
            null
        }
    }

    fun drain(): List<LocationSample> {
        if (buffer.isEmpty()) return emptyList()
        val copy = buffer.toList()
        buffer.clear()
        firstSampleTimeMs = null
        return copy
    }

    fun clear() {
        buffer.clear()
        firstSampleTimeMs = null
    }
}

/**
 * Điều phối vòng đời chia sẻ vị trí giữa UI và Foreground Service [SosLocationService].
 */
class LocationSharingCoordinator(
    private val appContext: Context,
    private val locationTracker: LocationTracker,
    private val permissionGate: PermissionGate,
) {
    private val _state = MutableStateFlow(
        LiveLocationUiState(
            batteryPercent = DeviceTelemetry.readBatteryPercent(appContext),
            permissionLevel = permissionGate.locationPermissionLevel(),
            isGpsEnabled = locationTracker.isLocationEnabled(),
        ),
    )
    val state: StateFlow<LiveLocationUiState> = _state.asStateFlow()

    private val _externalStopEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val externalStopEvents: SharedFlow<String> = _externalStopEvents.asSharedFlow()

    fun refreshDeviceAndPermissionState() {
        _state.update {
            it.copy(
                permissionLevel = permissionGate.locationPermissionLevel(),
                isGpsEnabled = locationTracker.isLocationEnabled(),
                batteryPercent = DeviceTelemetry.readBatteryPercent(appContext) ?: it.batteryPercent,
            )
        }
    }

    /**
     * Ghi nhận thời điểm người dùng chủ động đồng ý chia sẻ vị trí.
     */
    fun recordConsent(): String {
        val nowIso = formatUtcIsoNow()
        _state.update {
            it.copy(
                consent = LocationSharingConsent(
                    granted = true,
                    consentAtIso = nowIso,
                    revokedAtIso = null,
                ),
                statusNotice = null,
            )
        }
        return nowIso
    }

    fun revokeConsent() {
        val nowIso = formatUtcIsoNow()
        _state.update {
            it.copy(
                consent = it.consent.copy(
                    granted = false,
                    revokedAtIso = nowIso,
                ),
            )
        }
    }

    /**
     * Lấy vị trí một lần (dùng để hiển thị bản đồ ban đầu hoặc đính kèm lúc tạo SOS nếu có quyền).
     */
    suspend fun refreshOneShotLocation(): TrackedLocation? {
        refreshDeviceAndPermissionState()
        val level = permissionGate.locationPermissionLevel()
        if (level == LocationPermissionLevel.NONE) {
            _state.update {
                it.copy(statusNotice = "Chưa có quyền vị trí — cấp quyền để hiển thị vị trí thật.")
            }
            return null
        }

        val result = locationTracker.getCurrentLocation()
        val loc = result.getOrNull() ?: return null
        val address = DeviceTelemetry.reverseGeocode(appContext, loc.latitude, loc.longitude)
        val battery = DeviceTelemetry.readBatteryPercent(appContext)

        _state.update { current ->
            current.copy(
                currentLocation = loc,
                address = address ?: current.address,
                batteryPercent = battery ?: current.batteryPercent,
                lastUpdatedEpochMs = loc.recordedAtEpochMs,
                permissionLevel = level,
                isGpsEnabled = locationTracker.isLocationEnabled(),
                statusNotice = if (level == LocationPermissionLevel.APPROXIMATE_ONLY) {
                    "Đang dùng vị trí gần đúng. Bật Vị trí chính xác trong Cài đặt để định vị tốt hơn."
                } else {
                    null
                },
            )
        }
        return loc
    }

    /**
     * Khởi chạy Foreground Service [SosLocationService] CHỈ KHI người dùng đã đồng ý
     * và ứng dụng có ít nhất quyền vị trí gần đúng.
     */
    fun startLiveSharing(
        eventId: String?,
        isTestMode: Boolean,
    ): Boolean {
        refreshDeviceAndPermissionState()
        if (!_state.value.consent.granted) {
            _state.update {
                it.copy(statusNotice = "Cần xác nhận đồng ý trước khi bật chia sẻ vị trí liên tục.")
            }
            return false
        }
        val level = permissionGate.locationPermissionLevel()
        if (level == LocationPermissionLevel.NONE) {
            _state.update {
                it.copy(statusNotice = "Chưa có quyền vị trí. Vui lòng cấp quyền để chia sẻ vị trí.")
            }
            return false
        }

        val intent = Intent(appContext, SosLocationService::class.java).apply {
            action = SosLocationService.ACTION_START_SHARING
            putExtra(SosLocationService.EXTRA_EVENT_ID, eventId)
            putExtra(SosLocationService.EXTRA_IS_TEST_MODE, isTestMode)
        }

        return try {
            ContextCompat.startForegroundService(appContext, intent)
            _state.update {
                it.copy(
                    isSharingActive = true,
                    activeEventId = eventId,
                    isTestMode = isTestMode,
                    statusNotice = if (level == LocationPermissionLevel.APPROXIMATE_ONLY) {
                        "Đang chia sẻ vị trí gần đúng — nên nâng lên Vị trí chính xác."
                    } else {
                        null
                    },
                )
            }
            true
        } catch (e: Exception) {
            val notice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            ) {
                "Android hạn chế khởi chạy dịch vụ vị trí từ nền. Hãy mở ứng dụng để chia sẻ vị trí."
            } else {
                "Không thể khởi chạy dịch vụ chia sẻ vị trí: ${e.localizedMessage ?: "thiếu quyền"}."
            }
            _state.update {
                it.copy(isSharingActive = false, isServiceRunning = false, statusNotice = notice)
            }
            false
        }
    }

    /**
     * Cập nhật server `eventId` nếu ban đầu service chạy trước hoặc chuyển từ local ID sang server ID.
     */
    fun bindEventId(eventId: String) {
        _state.update { it.copy(activeEventId = eventId) }
    }

    /**
     * Dừng chia sẻ vị trí ngay lập tức (từ UI hoặc khi kết thúc SOS).
     * Sau khi dừng tuyệt đối không thu thập hay gửi thêm điểm vị trí nào.
     */
    fun stopLiveSharing(clearTrail: Boolean = false) {
        val stopIntent = Intent(appContext, SosLocationService::class.java).apply {
            action = SosLocationService.ACTION_STOP_SHARING_SILENT
        }
        runCatching { appContext.stopService(stopIntent) }
        _state.update {
            it.copy(
                isServiceRunning = false,
                isSharingActive = false,
                activeEventId = null,
                trail = if (clearTrail) emptyList() else it.trail,
                statusNotice = null,
            )
        }
    }

    internal fun onServiceStarted(eventId: String?, isTestMode: Boolean) {
        _state.update {
            it.copy(
                isServiceRunning = true,
                isSharingActive = true,
                activeEventId = eventId ?: it.activeEventId,
                isTestMode = isTestMode,
            )
        }
    }

    internal fun onLocationSampleReceived(
        location: TrackedLocation,
        address: String?,
        batteryPercent: Int?,
        permissionLevel: LocationPermissionLevel,
    ) {
        _state.update { current ->
            if (!current.isSharingActive) return@update current
            val updatedTrail = (current.trail + location).takeLast(MAX_TRAIL_POINTS)
            current.copy(
                currentLocation = location,
                trail = updatedTrail,
                address = address ?: current.address,
                batteryPercent = batteryPercent ?: current.batteryPercent,
                lastUpdatedEpochMs = location.recordedAtEpochMs,
                permissionLevel = permissionLevel,
                isGpsEnabled = true,
            )
        }
    }

    internal fun onGpsStateChanged(enabled: Boolean) {
        _state.update {
            it.copy(
                isGpsEnabled = enabled,
                statusNotice = if (!enabled) {
                    "GPS đang tắt — hãy bật Dịch vụ vị trí để tiếp tục cập nhật tọa độ chính xác."
                } else {
                    null
                },
            )
        }
    }

    internal fun onServiceError(notice: String, stopSharingFlag: Boolean = false) {
        _state.update {
            it.copy(
                isServiceRunning = if (stopSharingFlag) false else it.isServiceRunning,
                isSharingActive = if (stopSharingFlag) false else it.isSharingActive,
                statusNotice = notice,
            )
        }
    }

    internal fun onStoppedFromService(reason: String) {
        _state.update {
            it.copy(
                isServiceRunning = false,
                isSharingActive = false,
                activeEventId = null,
                statusNotice = null,
            )
        }
        _externalStopEvents.tryEmit(reason)
    }

    companion object {
        private const val MAX_TRAIL_POINTS = 200
    }
}
