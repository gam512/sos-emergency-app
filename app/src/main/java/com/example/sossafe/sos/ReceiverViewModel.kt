package com.example.sossafe.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.EmergencyType
import com.example.sossafe.MockData
import com.example.sossafe.data.repository.ApiHttpException
import com.example.sossafe.data.repository.SosRepository
import com.example.sossafe.location.LiveLocationUiState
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

data class ReceiverUiState(
    val eventId: String,
    val isPreviewMode: Boolean = false,
    val isLoading: Boolean = true,
    val isSubmittingAck: Boolean = false,
    val isEventEnded: Boolean = false,
    val senderName: String = "",
    val senderPhone: String = "",
    val emergencyType: EmergencyType = EmergencyType.OTHER,
    val message: String = "",
    val createdAt: String = "",
    val endedAt: String? = null,
    val latestLocation: TrackedLocation? = null,
    val address: String? = null,
    val batteryPercent: Int? = null,
    val lastLocationAt: String? = null,
    val myDeliveryStatus: DeliveryStatus = DeliveryStatus.DELIVERED,
    val myAcknowledgedAt: String? = null,
    val authRequired: Boolean = false,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
) {
    val hasAcknowledged: Boolean
        get() = myDeliveryStatus == DeliveryStatus.ACKNOWLEDGED
}

/**
 * ViewModel cho màn hình phía người nhận (`receiver/{id}`), scope theo `NavBackStackEntry`.
 *
 * - Hỗ trợ cả chế độ thật (mở từ FCM/SMS deep link, gọi `GET /sos/{id}/recipient-view` & `POST /sos/{id}/ack`)
 *   và chế độ xem thử (`eventId == PREVIEW_EVENT_ID`, mở từ nút "Xem như người thân" ở `MapScreen`).
 * - Xử lý HTTP 401 (`authRequired = true`) để `Navigation` giữ deep link, đưa qua `LOGIN` rồi quay lại đúng sự kiện.
 * - Xử lý sự kiện đã kết thúc (`isEventEnded = true`) và cập nhật tự động qua polling + FCM `SOS_ENDED`.
 */
class ReceiverViewModel(
    private val eventId: String,
    private val sosRepository: SosRepository,
    private val sosRealtimeBus: SosRealtimeBus? = null,
    private val previewLocationSnapshot: LiveLocationUiState? = null,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReceiverUiState(
            eventId = eventId,
            isPreviewMode = eventId == PREVIEW_EVENT_ID,
        ),
    )
    val uiState: StateFlow<ReceiverUiState> = _uiState.asStateFlow()

    private var ackIdempotencyKey: String? = null
    private var pollingJob: Job? = null

    init {
        if (eventId == PREVIEW_EVENT_ID) {
            loadPreviewState()
        } else {
            loadRecipientView()
            observeRealtimeEvents()
        }
    }

    fun refresh() {
        if (eventId == PREVIEW_EVENT_ID) return
        loadRecipientView(showSpinner = false)
    }

    /**
     * Người nhận bấm "Đã nhận được / Tôi đang hỗ trợ" -> gọi `POST /sos/{id}/ack` (hoặc xếp `SosOutbox` nếu mất mạng).
     * Dùng 1 `Idempotency-Key` duy nhất chống bấm đúp.
     */
    fun acknowledge(note: String? = "Tôi đã nhận được cảnh báo và đang hỗ trợ.") {
        val current = _uiState.value
        if (current.isPreviewMode || current.isSubmittingAck || current.hasAcknowledged || current.isEventEnded) {
            return
        }

        val key = ackIdempotencyKey ?: idGenerator().also { ackIdempotencyKey = it }
        _uiState.update { it.copy(isSubmittingAck = true, errorMessage = null, infoMessage = null) }

        viewModelScope.launch {
            val result = sosRepository.acknowledgeSos(
                eventId = eventId,
                idempotencyKey = key,
                note = note,
            )
            result.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isSubmittingAck = false,
                        myDeliveryStatus = DeliveryStatus.ACKNOWLEDGED,
                        myAcknowledgedAt = res.acknowledgedAt,
                        infoMessage = "Đã gửi xác nhận hỗ trợ tới ${it.senderName.ifBlank { "người gửi" }}.",
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                if (err is ApiHttpException && err.httpCode == 401) {
                    _uiState.update {
                        it.copy(isSubmittingAck = false, authRequired = true, errorMessage = err.message)
                    }
                } else if (err is ApiHttpException && err.httpCode == 409) {
                    stopPolling()
                    _uiState.update {
                        it.copy(
                            isSubmittingAck = false,
                            isEventEnded = true,
                            infoMessage = "Sự kiện SOS này đã kết thúc.",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isSubmittingAck = false,
                            errorMessage = err.message ?: "Không thể gửi xác nhận. Vui lòng thử lại.",
                        )
                    }
                }
            }
        }
    }

    fun consumeAuthRequired() {
        _uiState.update { it.copy(authRequired = false) }
    }

    private fun loadPreviewState() {
        val loc = previewLocationSnapshot?.currentLocation ?: TrackedLocation(
            latitude = 10.7756587,
            longitude = 106.7004238,
            accuracyMeters = 8f,
        )
        _uiState.update {
            it.copy(
                isPreviewMode = true,
                isLoading = false,
                isEventEnded = false,
                senderName = MockData.USER_NAME,
                senderPhone = "0909999888",
                emergencyType = EmergencyType.ACCIDENT,
                message = "Bản xem thử: đây là màn hình người thân thấy khi nhận cảnh báo SOS của bạn.",
                createdAt = "Chế độ xem thử",
                latestLocation = loc,
                address = previewLocationSnapshot?.address ?: MockData.ADDRESS,
                batteryPercent = previewLocationSnapshot?.batteryPercent ?: 85,
                myDeliveryStatus = DeliveryStatus.DELIVERED,
            )
        }
    }

    private fun loadRecipientView(showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            }

            val result = sosRepository.getRecipientView(eventId)
            result.onSuccess { dto ->
                val ended = dto.status.equals("ENDED", ignoreCase = true)
                val loc = dto.latestLocation?.let {
                    TrackedLocation(
                        latitude = it.latitude,
                        longitude = it.longitude,
                        accuracyMeters = it.accuracyMeters ?: 10f,
                    )
                }
                val incomingStatus = DeliveryStatusMachine.fromApiValue(dto.myDeliveryStatus)
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        isEventEnded = ended,
                        senderName = dto.sender.displayName,
                        senderPhone = dto.sender.phoneE164,
                        emergencyType = parseEmergencyType(dto.emergencyType),
                        message = dto.message,
                        createdAt = dto.createdAt,
                        endedAt = dto.endedAt,
                        latestLocation = loc ?: current.latestLocation,
                        address = dto.latestLocation?.address ?: current.address,
                        batteryPercent = dto.latestLocation?.batteryPercent ?: current.batteryPercent,
                        lastLocationAt = dto.latestLocation?.recordedAt ?: current.lastLocationAt,
                        myDeliveryStatus = DeliveryStatusMachine.mergeStatus(
                            current.myDeliveryStatus,
                            incomingStatus,
                        ),
                        myAcknowledgedAt = dto.myAcknowledgedAt ?: current.myAcknowledgedAt,
                        errorMessage = null,
                    )
                }
                if (ended) stopPolling() else startPolling()
            }.onFailure { err ->
                if (err is ApiHttpException && err.httpCode == 401) {
                    stopPolling()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            authRequired = true,
                            errorMessage = "Vui lòng đăng nhập để xem cảnh báo SOS này.",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Không thể tải thông tin sự kiện SOS #$eventId.",
                        )
                    }
                }
            }
        }
    }

    private fun observeRealtimeEvents() {
        val bus = sosRealtimeBus ?: return
        viewModelScope.launch {
            bus.events.collect { event ->
                if (event is SosRealtimeEvent.RemoteRefreshRequested && event.sosEventId == eventId) {
                    if (event.eventType == "SOS_ENDED") {
                        stopPolling()
                        _uiState.update {
                            it.copy(
                                isEventEnded = true,
                                infoMessage = "Người gửi đã kết thúc SOS và báo an toàn.",
                            )
                        }
                    }
                    loadRecipientView(showSpinner = false)
                }
            }
        }
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            while (isActive && !_uiState.value.isEventEnded && !_uiState.value.isPreviewMode) {
                delay(POLL_INTERVAL_MS)
                loadRecipientView(showSpinner = false)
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
        const val PREVIEW_EVENT_ID = "preview"
        private const val POLL_INTERVAL_MS = 6_000L
    }
}
