package com.example.sossafe.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sossafe.EmergencyType
import com.example.sossafe.MockData
import com.example.sossafe.data.repository.ApiHttpException
import com.example.sossafe.data.repository.EndSosOutcome
import com.example.sossafe.data.repository.SosRepository
import com.example.sossafe.location.LocationSharingCoordinator
import com.example.sossafe.location.TrackedLocation
import com.example.sossafe.messaging.SosRealtimeBus
import com.example.sossafe.messaging.SosRealtimeEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class SosEventDetailUiState(
    val eventId: String,
    val isLoading: Boolean = true,
    val isEnding: Boolean = false,
    val isActive: Boolean = false,
    val isQueuedOffline: Boolean = false,
    val isTestMode: Boolean = false,
    val emergencyType: EmergencyType = EmergencyType.OTHER,
    val message: String = "",
    val otpCode: String? = null,
    val createdAt: String = "",
    val endedAt: String? = null,
    val address: String? = null,
    val latestLocation: TrackedLocation? = null,
    val batteryPercent: Int? = null,
    val recipients: List<SosRecipientUi> = emptyList(),
    val errorMessage: String? = null,
    val authRequired: Boolean = false,
)

/**
 * ViewModel cho màn hình Chi tiết sự kiện SOS (phía người gửi), scope theo `NavBackStackEntry` (`sos_detail/{id}`).
 */
class SosEventDetailViewModel(
    private val eventId: String,
    private val sosRepository: SosRepository,
    private val locationSharingCoordinator: LocationSharingCoordinator? = null,
    private val sosRealtimeBus: SosRealtimeBus? = null,
    private val activeSessionFallback: SosSessionUiState? = null,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(SosEventDetailUiState(eventId = eventId))
    val uiState: StateFlow<SosEventDetailUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null

    init {
        loadDetail()
        observeRealtimeUpdates()
    }

    fun refresh() {
        loadDetail(showSpinner = false)
    }

    fun endEvent(reason: String = "USER_SAFE") {
        val current = _uiState.value
        if (current.isEnding || !current.isActive) return

        // Dừng ngay Foreground Service & gỡ callback vị trí trước khi gọi API kết thúc
        locationSharingCoordinator?.stopLiveSharing(clearTrail = false)
        stopPolling()

        _uiState.update { it.copy(isEnding = true, errorMessage = null) }
        viewModelScope.launch {
            when (val outcome = sosRepository.endSos(eventId, idGenerator(), reason)) {
                is EndSosOutcome.Ended -> {
                    _uiState.update {
                        it.copy(
                            isEnding = false,
                            isActive = false,
                            isQueuedOffline = false,
                            endedAt = outcome.endedAtIso,
                            errorMessage = null,
                        )
                    }
                }
                is EndSosOutcome.QueuedOffline -> {
                    _uiState.update {
                        it.copy(
                            isEnding = false,
                            isActive = false,
                            isQueuedOffline = true,
                            endedAt = formatUtcIsoNow(),
                            errorMessage = outcome.reason,
                        )
                    }
                }
                is EndSosOutcome.AuthExpired -> {
                    _uiState.update {
                        it.copy(
                            isEnding = false,
                            authRequired = true,
                            errorMessage = outcome.message,
                        )
                    }
                }
                is EndSosOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            isEnding = false,
                            errorMessage = outcome.message,
                        )
                    }
                }
            }
        }
    }

    fun consumeAuthRequired() {
        _uiState.update { it.copy(authRequired = false) }
    }

    private fun loadDetail(showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }

            // Nếu sự kiện đang mở là phiên offline cục bộ (local-sos-*) -> hiển thị thẳng state đang chạy
            if (eventId.startsWith("local-sos-") && activeSessionFallback?.activeEventId == eventId) {
                applyActiveSessionFallback(activeSessionFallback)
                return@launch
            }

            val result = sosRepository.getSosDetail(eventId)
            result.onSuccess { dto ->
                val active = dto.status.equals("ACTIVE", ignoreCase = true)
                val serverLocation = dto.latestLocation?.let { loc ->
                    TrackedLocation(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        accuracyMeters = loc.accuracyMeters ?: 10f,
                    )
                }
                _uiState.update { current ->
                    val existingById = current.recipients.associateBy { it.recipientId }
                    val mergedRecipients = dto.recipients.map { rDto ->
                        val incoming = rDto.toUiModel()
                        val existing = existingById[incoming.recipientId]
                        if (existing != null) {
                            val merged = DeliveryStatusMachine.mergeStatus(existing.status, incoming.status)
                            incoming.copy(
                                status = merged,
                                statusLabel = DeliveryStatusMachine.displayLabel(merged, incoming.hasAccount),
                                rawStatus = merged.name,
                            )
                        } else {
                            incoming
                        }
                    }
                    current.copy(
                        isLoading = false,
                        isActive = active,
                        isQueuedOffline = false,
                        isTestMode = dto.isTestMode,
                        emergencyType = parseEmergencyType(dto.emergencyType),
                        message = dto.message,
                        otpCode = dto.otpCode?.takeIf { it.isNotBlank() },
                        createdAt = dto.createdAt,
                        endedAt = dto.endedAt,
                        address = dto.latestLocation?.address ?: current.address,
                        latestLocation = serverLocation ?: current.latestLocation,
                        batteryPercent = dto.latestLocation?.batteryPercent ?: current.batteryPercent,
                        recipients = mergedRecipients,
                        errorMessage = null,
                    )
                }
                if (active) startPolling() else stopPolling()
            }.onFailure { err ->
                if (err is ApiHttpException && err.httpCode == 401) {
                    _uiState.update {
                        it.copy(isLoading = false, authRequired = true, errorMessage = err.message)
                    }
                    return@launch
                }

                // Fallback về phiên đang chạy hoặc bản ghi lịch sử mẫu để không trắng màn hình khi chưa có server
                if (activeSessionFallback?.activeEventId == eventId) {
                    applyActiveSessionFallback(activeSessionFallback, err.message)
                } else {
                    val mockMatch = MockData.history.firstOrNull { it.id == eventId }
                    if (mockMatch != null) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isActive = false,
                                emergencyType = mockMatch.type,
                                message = mockMatch.message,
                                createdAt = mockMatch.time,
                                address = mockMatch.address,
                                recipients = MockData.deliveries.mapIndexed { idx, (name, status) ->
                                    SosRecipientUi(
                                        recipientId = "mock-rec-$idx",
                                        contactId = "contact-${idx + 1}",
                                        name = name,
                                        phoneMasked = "09•• ••• 00$idx",
                                        phoneE164 = "",
                                        hasAccount = idx != 2,
                                        canAck = idx != 2,
                                        status = status,
                                        statusLabel = DeliveryStatusMachine.displayLabel(status, idx != 2),
                                        rawStatus = status.name,
                                    )
                                },
                                errorMessage = "Đang xem bản lưu cục bộ (chưa kết nối được máy chủ).",
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = err.message ?: "Không thể tải chi tiết sự kiện SOS.",
                            )
                        }
                    }
                }
            }
        }
    }

    private fun applyActiveSessionFallback(session: SosSessionUiState, note: String? = null) {
        val live = locationSharingCoordinator?.state?.value
        _uiState.update {
            it.copy(
                isLoading = false,
                isActive = session.phase == SosEventPhase.ACTIVE || session.phase == SosEventPhase.QUEUED_OFFLINE,
                isQueuedOffline = session.phase == SosEventPhase.QUEUED_OFFLINE,
                isTestMode = session.isTestMode,
                emergencyType = session.emergencyType,
                message = session.message,
                otpCode = session.otpCode,
                createdAt = session.createdAtIso ?: "Vừa tạo",
                endedAt = session.endedAtIso,
                address = live?.address,
                latestLocation = live?.currentLocation,
                batteryPercent = live?.batteryPercent,
                recipients = session.recipients,
                errorMessage = note ?: session.errorMessage,
            )
        }
    }

    private fun observeRealtimeUpdates() {
        val bus = sosRealtimeBus ?: return
        viewModelScope.launch {
            bus.events.collect { event ->
                when (event) {
                    is SosRealtimeEvent.RecipientStatusUpdated -> {
                        if (event.sosEventId != eventId) return@collect
                        _uiState.update { current ->
                            current.copy(
                                recipients = current.recipients.map { r ->
                                    if (r.recipientId == event.recipientId) {
                                        val merged = DeliveryStatusMachine.mergeStatus(r.status, event.status)
                                        r.copy(
                                            status = merged,
                                            statusLabel = DeliveryStatusMachine.displayLabel(merged, r.hasAccount),
                                            rawStatus = merged.name,
                                            deliveryChannel = event.channel.name,
                                        )
                                    } else {
                                        r
                                    }
                                },
                            )
                        }
                    }
                    is SosRealtimeEvent.RemoteRefreshRequested -> {
                        if (event.sosEventId == eventId) {
                            loadDetail(showSpinner = false)
                        }
                    }
                    is SosRealtimeEvent.OpenReceiverEvent,
                    is SosRealtimeEvent.GestureSosTriggered -> Unit
                }
            }
        }
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            while (isActive && _uiState.value.isActive) {
                delay(POLL_INTERVAL_MS)
                loadDetail(showSpinner = false)
            }
        }
    }

    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }

    private fun parseEmergencyType(raw: String): EmergencyType =
        EmergencyType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: EmergencyType.OTHER

    companion object {
        private const val POLL_INTERVAL_MS = 5_000L
    }
}
