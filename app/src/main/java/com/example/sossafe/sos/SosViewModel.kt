package com.example.sossafe.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sossafe.Contact
import com.example.sossafe.EmergencyType
import com.example.sossafe.core.contract.SosOutbox
import com.example.sossafe.data.remote.SosLocationDto
import com.example.sossafe.data.repository.CreateSosOutcome
import com.example.sossafe.data.repository.CreateSosParams
import com.example.sossafe.data.repository.EndSosOutcome
import com.example.sossafe.data.repository.SosRepository
import com.example.sossafe.location.LocationSharingCoordinator
import com.example.sossafe.messaging.SmsDispatchOutcome
import com.example.sossafe.messaging.SosRealtimeBus
import com.example.sossafe.messaging.SosRealtimeEvent
import com.example.sossafe.messaging.SosSmsSender
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * ViewModel quản lý vòng đời sự kiện SOS theo máy trạng thái:
 * `IDLE → CREATING → ACTIVE → ENDING → ENDED` (và nhánh `QUEUED_OFFLINE` / `FAILED`).
 *
 * Chống bấm trùng hai lớp:
 * 1. Một `Idempotency-Key` duy nhất sinh cho mỗi phiên SOS (lưu tại [prepareNewSession]).
 * 2. Khóa [createMutex] + kiểm tra [inFlightCreateKey] ngăn gửi trùng khi `LaunchedEffect`
 *    hết đếm ngược và nút "Bỏ qua đếm ngược" kích hoạt đồng thời.
 */
class SosViewModel(
    private val sosRepository: SosRepository,
    private val sosOutbox: SosOutbox,
    private val locationSharingCoordinator: LocationSharingCoordinator? = null,
    private val sosSmsSender: SosSmsSender? = null,
    private val sosRealtimeBus: SosRealtimeBus? = null,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(SosSessionUiState())
    val uiState: StateFlow<SosSessionUiState> = _uiState.asStateFlow()

    private val createMutex = Mutex()
    private val endMutex = Mutex()

    private var preparedSessionKey: String? = null
    private var lastCreateParams: CreateSosParams? = null
    private var inFlightCreateKey: String? = null
    private var statusPollingJob: Job? = null

    init {
        viewModelScope.launch {
            sosOutbox.observePendingCount().collect { count ->
                _uiState.update { it.copy(pendingOutboxCount = count) }
            }
        }
        locationSharingCoordinator?.let { coordinator ->
            viewModelScope.launch {
                coordinator.externalStopEvents.collect {
                    val current = _uiState.value
                    if (current.phase == SosEventPhase.ACTIVE ||
                        current.phase == SosEventPhase.QUEUED_OFFLINE
                    ) {
                        stopStatusPolling()
                        inFlightCreateKey = null
                        preparedSessionKey = null
                        _uiState.update {
                            it.copy(
                                phase = SosPhaseMachine.transition(it.phase, SosEventPhase.ENDED),
                                endedAtIso = formatUtcIsoNow(),
                            )
                        }
                    }
                }
            }
        }
        sosRealtimeBus?.let { bus ->
            viewModelScope.launch {
                bus.events.collect { event ->
                    when (event) {
                        is SosRealtimeEvent.RecipientStatusUpdated -> {
                            val activeId = _uiState.value.activeEventId ?: return@collect
                            if (event.sosEventId != activeId) return@collect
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
                            val currentServerId = _uiState.value.eventId ?: return@collect
                            if (event.sosEventId == currentServerId) {
                                refreshActiveEventStatus(currentServerId)
                            }
                        }

                        is SosRealtimeEvent.OpenReceiverEvent,
                        is SosRealtimeEvent.GestureSosTriggered -> Unit
                    }
                }
            }
        }
    }

    /**
     * Chuẩn bị một phiên SOS mới trước khi vào màn hình đếm ngược.
     * Sinh một `Idempotency-Key` duy nhất cho phiên này.
     */
    fun prepareNewSession(
        emergencyType: EmergencyType,
        recipients: List<Contact>,
        isTestMode: Boolean,
        message: String = defaultMessageFor(emergencyType),
    ) {
        val newKey = idGenerator()
        preparedSessionKey = newKey
        inFlightCreateKey = null
        lastCreateParams = null
        _uiState.update { current ->
            SosSessionUiState(
                phase = SosEventPhase.IDLE,
                idempotencyKey = newKey,
                emergencyType = emergencyType,
                message = message,
                otpCode = null,
                isTestMode = isTestMode,
                recipients = recipients.map { it.toPendingRecipientUi(isOffline = false) },
                pendingOutboxCount = current.pendingOutboxCount,
            )
        }
    }

    /**
     * Kích hoạt tạo sự kiện SOS khi hết đếm ngược hoặc người dùng bấm "Bỏ qua đếm ngược".
     * An toàn tuyệt đối nếu bị gọi 2 lần gần như cùng lúc.
     */
    fun triggerCreateSos(
        emergencyType: EmergencyType,
        recipients: List<Contact>,
        isTestMode: Boolean,
        message: String = defaultMessageFor(emergencyType),
        location: SosLocationDto? = null,
        locationConsentAtIso: String? = null,
    ) {
        viewModelScope.launch {
            val sessionKey = createMutex.withLock {
                val current = _uiState.value
                val key = preparedSessionKey ?: idGenerator().also { preparedSessionKey = it }

                // Chặn bấm trùng: phiên này đã/đang gửi hoặc đang ACTIVE/QUEUED_OFFLINE
                val alreadyHandled = inFlightCreateKey == key ||
                    (
                        current.idempotencyKey == key &&
                            current.phase in setOf(
                                SosEventPhase.CREATING,
                                SosEventPhase.ACTIVE,
                                SosEventPhase.QUEUED_OFFLINE,
                            )
                        )
                if (alreadyHandled) {
                    return@launch
                }

                inFlightCreateKey = key
                val nextPhase = SosPhaseMachine.transition(current.phase, SosEventPhase.CREATING)
                _uiState.update {
                    it.copy(
                        phase = nextPhase,
                        idempotencyKey = key,
                        emergencyType = emergencyType,
                        message = message,
                        otpCode = null,
                        isTestMode = isTestMode,
                        recipients = recipients.map { contact ->
                            contact.toPendingRecipientUi(isOffline = false)
                        },
                        isQueuedOffline = false,
                        errorMessage = null,
                        authRequired = false,
                    )
                }
                key
            }

            val liveState = locationSharingCoordinator?.state?.value
            val consentAt = locationConsentAtIso ?: liveState?.consent?.takeIf { it.granted }?.consentAtIso
            val initialLocation = location ?: if (consentAt != null) {
                locationSharingCoordinator?.refreshOneShotLocation()
                locationSharingCoordinator?.state?.value?.toInitialSosLocationDto()
            } else {
                null
            }

            val params = CreateSosParams(
                idempotencyKey = sessionKey,
                emergencyType = emergencyType,
                message = message,
                recipients = recipients,
                isTestMode = isTestMode,
                location = initialLocation,
                locationConsentAtIso = consentAt,
            )
            lastCreateParams = params
            executeCreate(params)
        }
    }

    /**
     * Thử gửi lại khi trạng thái là [SosEventPhase.FAILED], tái sử dụng ĐÚNG `Idempotency-Key` cũ.
     */
    fun retryCreateSos() {
        val params = lastCreateParams ?: return
        viewModelScope.launch {
            val canProceed = createMutex.withLock {
                val current = _uiState.value
                if (current.phase != SosEventPhase.FAILED) return@withLock false
                val nextPhase = SosPhaseMachine.transition(current.phase, SosEventPhase.CREATING)
                inFlightCreateKey = params.idempotencyKey
                _uiState.update {
                    it.copy(
                        phase = nextPhase,
                        errorMessage = null,
                        authRequired = false,
                    )
                }
                true
            }
            if (canProceed) {
                executeCreate(params)
            }
        }
    }

    /**
     * Kết thúc sự kiện SOS đang chạy hoặc đang nằm trong hàng đợi offline.
     */
    fun endActiveSos(
        reason: String = "USER_SAFE",
        onCompleted: () -> Unit = {},
    ) {
        // Dừng ngay polling & Foreground Service trước cả khi gọi API /end
        stopStatusPolling()
        locationSharingCoordinator?.stopLiveSharing(clearTrail = false)

        viewModelScope.launch {
            val targetEventId = endMutex.withLock {
                val current = _uiState.value
                if (current.phase == SosEventPhase.ENDING || current.phase == SosEventPhase.ENDED) {
                    return@launch
                }
                val id = current.activeEventId
                if (id == null) {
                    resetInternal()
                    onCompleted()
                    return@launch
                }
                if (SosPhaseMachine.canTransition(current.phase, SosEventPhase.ENDING)) {
                    _uiState.update {
                        it.copy(
                            phase = SosPhaseMachine.transition(it.phase, SosEventPhase.ENDING),
                            errorMessage = null,
                        )
                    }
                }
                id
            }

            val endKey = idGenerator()
            when (val outcome = sosRepository.endSos(targetEventId, endKey, reason)) {
                is EndSosOutcome.Ended -> {
                    _uiState.update {
                        it.copy(
                            phase = SosPhaseMachine.transition(it.phase, SosEventPhase.ENDED),
                            endedAtIso = outcome.endedAtIso,
                            isQueuedOffline = false,
                            errorMessage = null,
                        )
                    }
                    inFlightCreateKey = null
                    preparedSessionKey = null
                    onCompleted()
                }

                is EndSosOutcome.QueuedOffline -> {
                    _uiState.update {
                        it.copy(
                            phase = SosPhaseMachine.transition(it.phase, SosEventPhase.ENDED),
                            isQueuedOffline = true,
                            errorMessage = outcome.reason,
                        )
                    }
                    inFlightCreateKey = null
                    preparedSessionKey = null
                    onCompleted()
                }

                is EndSosOutcome.AuthExpired -> {
                    _uiState.update {
                        it.copy(
                            phase = SosPhaseMachine.transition(it.phase, SosEventPhase.FAILED),
                            authRequired = true,
                            errorMessage = outcome.message,
                        )
                    }
                }

                is EndSosOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            phase = SosPhaseMachine.transition(it.phase, SosEventPhase.ACTIVE),
                            errorMessage = outcome.message,
                        )
                    }
                }
            }
        }
    }

    /**
     * Hủy trước khi tạo sự kiện (khi người dùng nhập đúng PIN ở `CountdownScreen` — phần Chí Hải).
     */
    fun cancelBeforeSend() {
        viewModelScope.launch {
            createMutex.withLock {
                resetInternal()
            }
        }
    }

    fun resetToIdle() {
        viewModelScope.launch {
            createMutex.withLock {
                resetInternal()
            }
        }
    }

    fun consumeAuthRequired() {
        _uiState.update { it.copy(authRequired = false) }
    }

    private suspend fun executeCreate(params: CreateSosParams) {
        when (val outcome = sosRepository.createSos(params)) {
            is CreateSosOutcome.Active -> {
                val res = outcome.response
                val uiRecipients = if (res.recipients.isNotEmpty()) {
                    res.recipients.map { it.toUiModel() }
                } else {
                    params.recipients.map { it.toPendingRecipientUi(isOffline = false) }
                }
                _uiState.update {
                    it.copy(
                        phase = SosPhaseMachine.transition(it.phase, SosEventPhase.ACTIVE),
                        eventId = res.id,
                        otpCode = res.otpCode?.takeIf { code -> code.isNotBlank() },
                        isTestMode = res.isTestMode,
                        recipients = uiRecipients,
                        isQueuedOffline = false,
                        errorMessage = null,
                        createdAtIso = res.createdAt,
                    )
                }
                if (params.locationConsentAtIso != null) {
                    locationSharingCoordinator?.startLiveSharing(
                        eventId = res.id,
                        isTestMode = res.isTestMode,
                    )
                }
                dispatchSmsForSession(
                    sosEventId = res.id,
                    params = params,
                    recipients = uiRecipients,
                    otpCode = res.otpCode,
                )
                startStatusPolling(res.id)
            }

            is CreateSosOutcome.QueuedOffline -> {
                val pendingRecipients = params.recipients.map { contact ->
                    contact.toPendingRecipientUi(isOffline = true)
                }
                _uiState.update {
                    it.copy(
                        phase = SosPhaseMachine.transition(it.phase, SosEventPhase.QUEUED_OFFLINE),
                        localEventId = outcome.localEventId,
                        otpCode = null,
                        recipients = pendingRecipients,
                        isQueuedOffline = true,
                        errorMessage = outcome.reason,
                    )
                }
                if (params.locationConsentAtIso != null) {
                    locationSharingCoordinator?.startLiveSharing(
                        eventId = outcome.localEventId,
                        isTestMode = params.isTestMode,
                    )
                }
                // Ngay cả khi mất mạng Internet, vẫn gửi SMS qua mạng di động (nếu ngoài TEST MODE)
                dispatchSmsForSession(
                    sosEventId = outcome.localEventId,
                    params = params,
                    recipients = pendingRecipients,
                    otpCode = null,
                )
            }

            is CreateSosOutcome.AuthExpired -> {
                createMutex.withLock { inFlightCreateKey = null }
                _uiState.update {
                    it.copy(
                        phase = SosPhaseMachine.transition(it.phase, SosEventPhase.FAILED),
                        authRequired = true,
                        errorMessage = outcome.message,
                    )
                }
            }

            is CreateSosOutcome.Forbidden -> {
                createMutex.withLock { inFlightCreateKey = null }
                _uiState.update {
                    it.copy(
                        phase = SosPhaseMachine.transition(it.phase, SosEventPhase.FAILED),
                        errorMessage = outcome.message,
                    )
                }
            }

            is CreateSosOutcome.Failure -> {
                createMutex.withLock { inFlightCreateKey = null }
                _uiState.update {
                    it.copy(
                        phase = SosPhaseMachine.transition(it.phase, SosEventPhase.FAILED),
                        errorMessage = outcome.message,
                    )
                }
            }
        }
    }

    private fun dispatchSmsForSession(
        sosEventId: String,
        params: CreateSosParams,
        recipients: List<SosRecipientUi>,
        otpCode: String?,
    ) {
        val sender = sosSmsSender ?: return
        val outcome = sender.dispatchSosSms(
            sosEventId = sosEventId,
            emergencyType = params.emergencyType,
            message = params.message,
            recipients = recipients,
            location = params.location,
            otpCode = otpCode,
            isTestMode = params.isTestMode,
        )
        when (outcome) {
            is SmsDispatchOutcome.SimulatedTestMode -> {
                _uiState.update { it.copy(smsNotice = outcome.message, smsFallbackIntent = null) }
            }
            is SmsDispatchOutcome.DispatchedViaSmsManager -> {
                _uiState.update { it.copy(smsNotice = outcome.notice, smsFallbackIntent = null) }
            }
            is SmsDispatchOutcome.FallbackIntentRequired -> {
                _uiState.update {
                    it.copy(smsNotice = outcome.notice, smsFallbackIntent = outcome.intent)
                }
            }
            is SmsDispatchOutcome.NothingToSend -> {
                _uiState.update { it.copy(smsNotice = outcome.notice, smsFallbackIntent = null) }
            }
        }
    }

    /**
     * Đồng bộ trạng thái người nhận theo thời gian thực (phương án lai cho đồ án):
     * Polling có kiểm soát mỗi 5 giây khi sự kiện đang ACTIVE + làm mới tức thời khi FCM báo `SOS_STATUS_UPDATED`.
     */
    private fun startStatusPolling(eventId: String) {
        stopStatusPolling()
        statusPollingJob = viewModelScope.launch {
            while (isActive && _uiState.value.phase == SosEventPhase.ACTIVE) {
                delay(REALTIME_POLL_INTERVAL_MS)
                refreshActiveEventStatus(eventId)
            }
        }
    }

    private suspend fun refreshActiveEventStatus(eventId: String) {
        val detail = sosRepository.getSosDetail(eventId).getOrNull() ?: return
        _uiState.update { current ->
            if (current.eventId != eventId) return@update current
            val existingById = current.recipients.associateBy { it.recipientId }
            val mergedRecipients = detail.recipients.map { dto ->
                val incoming = dto.toUiModel()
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
            val serverEnded = detail.status.equals("ENDED", ignoreCase = true)
            current.copy(
                phase = if (serverEnded && SosPhaseMachine.canTransition(current.phase, SosEventPhase.ENDED)) {
                    SosPhaseMachine.transition(current.phase, SosEventPhase.ENDED)
                } else {
                    current.phase
                },
                otpCode = detail.otpCode?.takeIf { it.isNotBlank() } ?: current.otpCode,
                recipients = if (mergedRecipients.isNotEmpty()) mergedRecipients else current.recipients,
                endedAtIso = detail.endedAt ?: current.endedAtIso,
            )
        }
        if (detail.status.equals("ENDED", ignoreCase = true)) {
            stopStatusPolling()
            locationSharingCoordinator?.stopLiveSharing()
        }
    }

    private fun stopStatusPolling() {
        statusPollingJob?.cancel()
        statusPollingJob = null
    }

    private fun resetInternal() {
        stopStatusPolling()
        preparedSessionKey = null
        inFlightCreateKey = null
        lastCreateParams = null
        _uiState.update { current ->
            SosSessionUiState(
                phase = SosEventPhase.IDLE,
                pendingOutboxCount = current.pendingOutboxCount,
            )
        }
    }

    override fun onCleared() {
        stopStatusPolling()
        super.onCleared()
    }

    companion object {
        private const val REALTIME_POLL_INTERVAL_MS = 5_000L

        fun defaultMessageFor(type: EmergencyType): String = when (type) {
            EmergencyType.FIRE -> "Khẩn cấp: Cháy nổ! Tôi cần hỗ trợ ngay."
            EmergencyType.CRIME -> "Khẩn cấp: Nguy hiểm an ninh! Tôi cần hỗ trợ ngay."
            EmergencyType.ACCIDENT -> "Khẩn cấp: Tai nạn! Tôi cần hỗ trợ ngay."
            EmergencyType.MEDICAL -> "Khẩn cấp: Cần trợ giúp y tế ngay."
            EmergencyType.DISASTER -> "Khẩn cấp: Thiên tai! Tôi cần hỗ trợ ngay."
            EmergencyType.OTHER -> "Tôi đang gặp tình huống khẩn cấp, cần giúp đỡ ngay."
        }
    }
}
