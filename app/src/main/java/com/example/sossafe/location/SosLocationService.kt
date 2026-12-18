package com.example.sossafe.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.sossafe.MainActivity
import com.example.sossafe.R
import com.example.sossafe.SosApplication
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.core.contract.LocationSample
import com.example.sossafe.data.repository.UploadLocationOutcome
import com.example.sossafe.sos.formatUtcIsoNow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Foreground Service (`foregroundServiceType="location"`) duy trì cập nhật GPS liên tục
 * trong suốt phiên SOS có sự đồng ý của người dùng.
 *
 * - Hiển thị notification liên tục kèm nút **"Dừng chia sẻ"** (dừng ngay cả khi app đang đóng/khóa màn hình).
 * - Gom lô vị trí (mỗi 3 mẫu hoặc 15 giây) gửi lên server; khi offline tự đẩy sang `SosOutbox`.
 * - Ngay khi dừng: hủy `trackingJob` lập tức (gỡ callback vị trí) và xóa bộ đệm để không lưu/gửi thêm tọa độ.
 * - Không ghi log tọa độ GPS thô ở bất kỳ bản build nào.
 */
class SosLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var trackingJob: Job? = null
    private val batchAccumulator = LocationBatchAccumulator()

    private var activeEventId: String? = null
    private var isTestMode: Boolean = false
    private var lastGeocodeTimeMs: Long = 0L
    private var gpsReceiverRegistered: Boolean = false

    private val gpsStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != LocationManager.PROVIDERS_CHANGED_ACTION) return
            val container = (application as SosApplication).container
            val enabled = container.locationTracker.isLocationEnabled()
            container.locationSharingCoordinator.onGpsStateChanged(enabled)
            updateNotification(
                contentText = if (enabled) {
                    "Đang chia sẻ vị trí SOS trực tiếp"
                } else {
                    "GPS đang tắt – vui lòng bật lại Vị trí"
                },
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        registerGpsReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SHARING -> {
                stopSharingAndEndSos(reason = "STOPPED_FROM_NOTIFICATION")
                return START_NOT_STICKY
            }
            ACTION_STOP_SHARING_SILENT -> {
                stopTrackingOnly()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_SHARING, null -> {
                val container = (application as SosApplication).container
                val permissionLevel = container.permissionGate.locationPermissionLevel()
                if (permissionLevel == LocationPermissionLevel.NONE ||
                    !container.locationSharingCoordinator.state.value.consent.granted
                ) {
                    container.locationSharingCoordinator.onServiceError(
                        notice = "Thiếu quyền vị trí hoặc chưa có sự đồng ý chia sẻ.",
                        stopSharingFlag = true,
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                activeEventId = intent?.getStringExtra(EXTRA_EVENT_ID)
                    ?: container.locationSharingCoordinator.state.value.activeEventId
                isTestMode = intent?.getBooleanExtra(EXTRA_IS_TEST_MODE, false) ?: false

                val initialText = if (isTestMode) {
                    "Chế độ thử nghiệm – đang mô phỏng chia sẻ vị trí"
                } else {
                    "Đang chia sẻ vị trí trực tiếp với người thân"
                }

                try {
                    val notification = buildNotification(initialText)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (se: SecurityException) {
                    container.locationSharingCoordinator.onServiceError(
                        notice = "Không đủ quyền để chạy dịch vụ định vị nền.",
                        stopSharingFlag = true,
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                container.locationSharingCoordinator.onServiceStarted(activeEventId, isTestMode)
                startTrackingLoop()
                return START_REDELIVER_INTENT
            }
            else -> return START_NOT_STICKY
        }
    }

    private fun startTrackingLoop() {
        trackingJob?.cancel()
        batchAccumulator.clear()

        val container = (application as SosApplication).container
        val tracker = container.locationTracker
        val coordinator = container.locationSharingCoordinator
        val repository = container.sosRepository
        val permissionGate = container.permissionGate

        trackingJob = serviceScope.launch {
            tracker.observeLocationUpdates()
                .catch { error ->
                    val message = if (error is SecurityException) {
                        "Quyền vị trí đã bị thu hồi — đã dừng chia sẻ vị trí."
                    } else {
                        "Gián đoạn định vị GPS: ${error.localizedMessage ?: "không xác định"}."
                    }
                    coordinator.onServiceError(notice = message, stopSharingFlag = error is SecurityException)
                    if (error is SecurityException) {
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
                .collect { tracked ->
                    if (!coordinator.state.value.isSharingActive) return@collect

                    val battery = DeviceTelemetry.readBatteryPercent(applicationContext)
                    val nowMs = System.currentTimeMillis()
                    val resolvedAddress = if (nowMs - lastGeocodeTimeMs >= GEOCODE_THROTTLE_MS ||
                        coordinator.state.value.address == null
                    ) {
                        lastGeocodeTimeMs = nowMs
                        DeviceTelemetry.reverseGeocode(
                            applicationContext,
                            tracked.latitude,
                            tracked.longitude,
                        )
                    } else {
                        null
                    }

                    val level = permissionGate.locationPermissionLevel()
                    coordinator.onLocationSampleReceived(
                        location = tracked,
                        address = resolvedAddress,
                        batteryPercent = battery,
                        permissionLevel = level,
                    )

                    val accuracyLabel = "±${tracked.accuracyMeters.roundToInt()} m"
                    updateNotification(
                        contentText = if (isTestMode) {
                            "Chế độ thử · GPS $accuracyLabel"
                        } else {
                            "Đang chia sẻ vị trí SOS · GPS $accuracyLabel"
                        },
                    )

                    val eventId = coordinator.state.value.activeEventId ?: activeEventId
                    if (!eventId.isNullOrBlank()) {
                        val sample = LocationSample(
                            latitude = tracked.latitude,
                            longitude = tracked.longitude,
                            accuracyMeters = tracked.accuracyMeters,
                            speedMps = tracked.speedMps,
                            bearingDegrees = tracked.bearingDegrees,
                            batteryPercent = battery,
                            recordedAtIso = formatUtcIsoNow(tracked.recordedAtEpochMs),
                        )
                        val readyBatch = batchAccumulator.add(sample, nowMs)
                        if (readyBatch != null) {
                            when (
                                repository.uploadLocationBatch(
                                    eventId = eventId,
                                    idempotencyKey = UUID.randomUUID().toString(),
                                    samples = readyBatch,
                                )
                            ) {
                                is UploadLocationOutcome.EventAlreadyEnded -> {
                                    stopTrackingOnly()
                                    coordinator.onStoppedFromService("EVENT_ENDED_ON_SERVER")
                                    stopSelf()
                                }
                                else -> Unit
                            }
                        }
                    }
                }
        }
    }

    private fun stopSharingAndEndSos(reason: String) {
        val container = (application as SosApplication).container
        val eventIdToEnd = container.locationSharingCoordinator.state.value.activeEventId ?: activeEventId

        // 1. Dừng ngay việc thu thập vị trí và hủy buffer (tuyệt đối không lưu/gửi thêm sau khi dừng)
        stopTrackingOnly()
        container.locationSharingCoordinator.onStoppedFromService(reason)

        // 2. Gọi API kết thúc sự kiện (hoặc đẩy SosOutbox nếu mất mạng) rồi tắt service
        if (!eventIdToEnd.isNullOrBlank()) {
            serviceScope.launch {
                withContext(NonCancellable) {
                    runCatching {
                        container.sosRepository.endSos(
                            eventId = eventIdToEnd,
                            idempotencyKey = UUID.randomUUID().toString(),
                            reason = reason,
                        )
                    }
                }
                stopForegroundCompat()
                stopSelf()
            }
        } else {
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun stopTrackingOnly() {
        trackingJob?.cancel()
        trackingJob = null
        batchAccumulator.clear()
        activeEventId = null
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, SosLocationService::class.java).apply {
            action = ACTION_STOP_SHARING
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_SHARING,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SOS Safe · Chia sẻ vị trí đang bật")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Dừng chia sẻ", stopPendingIntent)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Chia sẻ vị trí SOS trực tiếp",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Thông báo duy trì định vị GPS trong suốt phiên SOS và cho phép dừng chia sẻ ngay."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun registerGpsReceiver() {
        if (gpsReceiverRegistered) return
        val filter = IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION)
        ContextCompat.registerReceiver(
            this,
            gpsStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        gpsReceiverRegistered = true
    }

    override fun onDestroy() {
        stopTrackingOnly()
        if (gpsReceiverRegistered) {
            runCatching { unregisterReceiver(gpsStateReceiver) }
            gpsReceiverRegistered = false
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "sos_location_tracking"
        const val NOTIFICATION_ID = 4001

        const val ACTION_START_SHARING = "com.example.sossafe.location.ACTION_START_SHARING"
        const val ACTION_STOP_SHARING = "com.example.sossafe.location.ACTION_STOP_SHARING"
        const val ACTION_STOP_SHARING_SILENT = "com.example.sossafe.location.ACTION_STOP_SHARING_SILENT"

        const val EXTRA_EVENT_ID = "extra_event_id"
        const val EXTRA_IS_TEST_MODE = "extra_is_test_mode"

        private const val REQ_OPEN_APP = 201
        private const val REQ_STOP_SHARING = 202
        private const val GEOCODE_THROTTLE_MS = 30_000L
    }
}
