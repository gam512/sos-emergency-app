package com.example.sossafe.data.repository

import com.example.sossafe.BuildConfig
import com.example.sossafe.Contact
import com.example.sossafe.EmergencyType
import com.example.sossafe.core.contract.DeliveryReportChannel
import com.example.sossafe.core.contract.DeliveryReportStatus
import com.example.sossafe.core.contract.LocationSample
import com.example.sossafe.core.contract.PendingAck
import com.example.sossafe.core.contract.PendingDeliveryReport
import com.example.sossafe.core.contract.PendingFcmTokenSync
import com.example.sossafe.core.contract.PendingLocationBatch
import com.example.sossafe.core.contract.PendingSosCreate
import com.example.sossafe.core.contract.PendingSosEnd
import com.example.sossafe.core.contract.SosOutbox
import com.example.sossafe.core.safety.EmergencyNumberGuard
import com.example.sossafe.data.remote.AckSosRequestDto
import com.example.sossafe.data.remote.AckSosResponseDto
import com.example.sossafe.data.remote.ApiCallResult
import com.example.sossafe.data.remote.ApiErrorEnvelopeDto
import com.example.sossafe.data.remote.CreateSosRequestDto
import com.example.sossafe.data.remote.CreateSosResponseDto
import com.example.sossafe.data.remote.EndSosRequestDto
import com.example.sossafe.data.remote.LocationSampleDto
import com.example.sossafe.data.remote.RecipientViewResponseDto
import com.example.sossafe.data.remote.ReportDeliveryRequestDto
import com.example.sossafe.data.remote.SosApiService
import com.example.sossafe.data.remote.SosEventDetailResponseDto
import com.example.sossafe.data.remote.SosHistoryPageDto
import com.example.sossafe.data.remote.SosLocationDto
import com.example.sossafe.data.remote.UpdateFcmTokenRequestDto
import com.example.sossafe.data.remote.UploadLocationsRequestDto
import com.example.sossafe.data.remote.executeWithBackoff
import com.example.sossafe.sos.formatUtcIsoNow
import kotlinx.serialization.json.Json
import java.util.UUID

data class CreateSosParams(
    val idempotencyKey: String,
    val emergencyType: EmergencyType,
    val message: String,
    val recipients: List<Contact>,
    val isTestMode: Boolean,
    val location: SosLocationDto? = null,
    val locationConsentAtIso: String? = null,
    val createdAtIso: String = formatUtcIsoNow(),
)

sealed interface CreateSosOutcome {
    data class Active(val response: CreateSosResponseDto) : CreateSosOutcome
    data class QueuedOffline(
        val localEventId: String,
        val idempotencyKey: String,
        val reason: String,
    ) : CreateSosOutcome
    data class AuthExpired(val message: String) : CreateSosOutcome
    data class Forbidden(val message: String) : CreateSosOutcome
    data class Failure(
        val httpCode: Int?,
        val message: String,
        val isRetryable: Boolean,
    ) : CreateSosOutcome
}

sealed interface EndSosOutcome {
    data class Ended(val eventId: String, val endedAtIso: String) : EndSosOutcome
    data class QueuedOffline(val eventId: String, val reason: String) : EndSosOutcome
    data class AuthExpired(val message: String) : EndSosOutcome
    data class Failure(val httpCode: Int?, val message: String) : EndSosOutcome
}

sealed interface UploadLocationOutcome {
    data class Uploaded(val acceptedCount: Int) : UploadLocationOutcome
    data class QueuedOffline(val sampleCount: Int) : UploadLocationOutcome
    data object EventAlreadyEnded : UploadLocationOutcome
    data class Failure(val httpCode: Int?, val message: String) : UploadLocationOutcome
}

interface SosRepository {
    suspend fun createSos(params: CreateSosParams): CreateSosOutcome
    suspend fun endSos(
        eventId: String,
        idempotencyKey: String,
        reason: String = "USER_SAFE",
    ): EndSosOutcome
    suspend fun uploadLocationBatch(
        eventId: String,
        idempotencyKey: String,
        samples: List<LocationSample>,
    ): UploadLocationOutcome
    suspend fun getSosDetail(eventId: String): Result<SosEventDetailResponseDto>
    suspend fun getSosHistory(
        filter: String = "ALL",
        page: Int = 1,
        pageSize: Int = 20,
    ): Result<SosHistoryPageDto>
    suspend fun getRecipientView(eventId: String): Result<RecipientViewResponseDto>
    suspend fun reportDelivery(
        eventId: String,
        recipientId: String,
        idempotencyKey: String,
        status: DeliveryReportStatus,
        channel: DeliveryReportChannel,
        errorCode: String? = null,
    ): Result<Unit>
    suspend fun acknowledgeSos(
        eventId: String,
        idempotencyKey: String,
        note: String? = null,
    ): Result<AckSosResponseDto>
    suspend fun updateFcmToken(deviceId: String, fcmToken: String): Result<Unit>
    suspend fun fetchContacts(): Result<List<Contact>>
}

class DefaultSosRepository(
    private val apiService: SosApiService,
    private val sosOutbox: SosOutbox,
    private val json: Json,
    private val retryMaxAttempts: Int = 3,
    private val retryInitialDelayMs: Long = 400L,
    private val delayFn: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    private val nowIsoProvider: () -> String = { formatUtcIsoNow() },
) : SosRepository {

    override suspend fun createSos(params: CreateSosParams): CreateSosOutcome {
        val safeContacts = params.recipients.filterNot {
            EmergencyNumberGuard.isEmergencyNumber(it.phone)
        }
        val normalizedPhones = safeContacts.map { EmergencyNumberGuard.normalizePhoneE164(it.phone) }
            .filter { it.isNotBlank() }

        val requestDto = CreateSosRequestDto(
            emergencyType = params.emergencyType.name,
            message = params.message,
            recipientContactIds = safeContacts.map { it.id },
            recipientPhones = normalizedPhones,
            location = params.location,
            locationConsentAt = params.locationConsentAtIso,
            isTestMode = params.isTestMode,
            clientCreatedAt = params.createdAtIso,
        )

        val apiResult = executeWithBackoff(
            maxAttempts = retryMaxAttempts,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.createSos(
                idempotencyKey = params.idempotencyKey,
                body = requestDto,
            )
        }

        return when (apiResult) {
            is ApiCallResult.Success -> CreateSosOutcome.Active(apiResult.data)

            is ApiCallResult.NetworkError -> {
                enqueueCreateOffline(
                    params = params,
                    safeContacts = safeContacts,
                    normalizedPhones = normalizedPhones,
                    reason = "Không có kết nối mạng. Yêu cầu SOS đã lưu vào hàng đợi và sẽ tự gửi khi có mạng.",
                )
            }

            is ApiCallResult.HttpError -> when (apiResult.httpCode) {
                401 -> CreateSosOutcome.AuthExpired(apiResult.message)
                403 -> CreateSosOutcome.Forbidden(apiResult.message)
                429, in 500..599 -> enqueueCreateOffline(
                    params = params,
                    safeContacts = safeContacts,
                    normalizedPhones = normalizedPhones,
                    reason = "${apiResult.message} Đã lưu vào hàng đợi để tự đồng bộ.",
                )
                else -> CreateSosOutcome.Failure(
                    httpCode = apiResult.httpCode,
                    message = apiResult.message,
                    isRetryable = false,
                )
            }
        }
    }

    override suspend fun endSos(
        eventId: String,
        idempotencyKey: String,
        reason: String,
    ): EndSosOutcome {
        val endedAtIso = nowIsoProvider()

        // Nếu sự kiện được tạo offline chưa có server ID → xếp hàng đợi kết thúc theo thứ tự FIFO
        if (eventId.startsWith(LOCAL_EVENT_PREFIX)) {
            sosOutbox.enqueueSosEnd(
                PendingSosEnd(
                    idempotencyKey = idempotencyKey,
                    sosEventId = eventId,
                    reason = reason,
                    endedAtIso = endedAtIso,
                ),
            )
            sosOutbox.triggerSyncNow()
            return EndSosOutcome.QueuedOffline(
                eventId = eventId,
                reason = "Đã ghi nhận hủy SOS ngoại tuyến; sẽ đồng bộ ngay khi có mạng.",
            )
        }

        val apiResult = executeWithBackoff(
            maxAttempts = retryMaxAttempts,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.endSos(
                eventId = eventId,
                idempotencyKey = idempotencyKey,
                body = EndSosRequestDto(reason = reason, endedAt = endedAtIso),
            )
        }

        return when (apiResult) {
            is ApiCallResult.Success -> EndSosOutcome.Ended(
                eventId = apiResult.data.id,
                endedAtIso = apiResult.data.endedAt,
            )

            is ApiCallResult.NetworkError -> {
                sosOutbox.enqueueSosEnd(
                    PendingSosEnd(
                        idempotencyKey = idempotencyKey,
                        sosEventId = eventId,
                        reason = reason,
                        endedAtIso = endedAtIso,
                    ),
                )
                sosOutbox.triggerSyncNow()
                EndSosOutcome.QueuedOffline(
                    eventId = eventId,
                    reason = "Mất mạng khi kết thúc SOS. Yêu cầu dừng đã đưa vào hàng đợi.",
                )
            }

            is ApiCallResult.HttpError -> when (apiResult.httpCode) {
                401 -> EndSosOutcome.AuthExpired(apiResult.message)
                // 409 Conflict nghĩa là sự kiện đã kết thúc trước đó trên server
                409 -> EndSosOutcome.Ended(eventId = eventId, endedAtIso = endedAtIso)
                429, in 500..599 -> {
                    sosOutbox.enqueueSosEnd(
                        PendingSosEnd(
                            idempotencyKey = idempotencyKey,
                            sosEventId = eventId,
                            reason = reason,
                            endedAtIso = endedAtIso,
                        ),
                    )
                    sosOutbox.triggerSyncNow()
                    EndSosOutcome.QueuedOffline(
                        eventId = eventId,
                        reason = "Máy chủ tạm bận; yêu cầu kết thúc SOS đã đưa vào hàng đợi.",
                    )
                }
                else -> EndSosOutcome.Failure(apiResult.httpCode, apiResult.message)
            }
        }
    }

    override suspend fun uploadLocationBatch(
        eventId: String,
        idempotencyKey: String,
        samples: List<LocationSample>,
    ): UploadLocationOutcome {
        if (samples.isEmpty()) return UploadLocationOutcome.Uploaded(0)

        // Nếu sự kiện tạo offline (local-sos-*) → đẩy luôn batch vị trí vào SosOutbox để đồng bộ theo thứ tự
        if (eventId.startsWith(LOCAL_EVENT_PREFIX)) {
            enqueueLocationsOffline(eventId, idempotencyKey, samples)
            return UploadLocationOutcome.QueuedOffline(samples.size)
        }

        val request = UploadLocationsRequestDto(
            samples = samples.map { s ->
                LocationSampleDto(
                    latitude = s.latitude,
                    longitude = s.longitude,
                    accuracyMeters = s.accuracyMeters,
                    speedMps = s.speedMps,
                    bearingDegrees = s.bearingDegrees,
                    batteryPercent = s.batteryPercent,
                    recordedAt = s.recordedAtIso,
                )
            },
        )

        val apiResult = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.uploadLocations(
                eventId = eventId,
                idempotencyKey = idempotencyKey,
                body = request,
            )
        }

        return when (apiResult) {
            is ApiCallResult.Success -> UploadLocationOutcome.Uploaded(apiResult.data.acceptedCount)
            is ApiCallResult.NetworkError -> {
                enqueueLocationsOffline(eventId, idempotencyKey, samples)
                UploadLocationOutcome.QueuedOffline(samples.size)
            }
            is ApiCallResult.HttpError -> when (apiResult.httpCode) {
                409 -> UploadLocationOutcome.EventAlreadyEnded
                429, in 500..599 -> {
                    enqueueLocationsOffline(eventId, idempotencyKey, samples)
                    UploadLocationOutcome.QueuedOffline(samples.size)
                }
                else -> UploadLocationOutcome.Failure(apiResult.httpCode, apiResult.message)
            }
        }
    }

    private suspend fun enqueueLocationsOffline(
        eventId: String,
        idempotencyKey: String,
        samples: List<LocationSample>,
    ) {
        sosOutbox.enqueueLocationBatch(
            PendingLocationBatch(
                idempotencyKey = idempotencyKey,
                sosEventId = eventId,
                samples = samples,
                enqueuedAtIso = nowIsoProvider(),
            ),
        )
        sosOutbox.triggerSyncNow()
    }

    override suspend fun getSosDetail(eventId: String): Result<SosEventDetailResponseDto> {
        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.getSosDetail(eventId)
        }
        return when (result) {
            is ApiCallResult.Success -> Result.success(result.data)
            is ApiCallResult.HttpError -> Result.failure(ApiHttpException(result.httpCode, result.message))
            is ApiCallResult.NetworkError -> Result.failure(result.throwable)
        }
    }

    override suspend fun getSosHistory(
        filter: String,
        page: Int,
        pageSize: Int,
    ): Result<SosHistoryPageDto> {
        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.getSosHistory(filter = filter, page = page, pageSize = pageSize)
        }
        return when (result) {
            is ApiCallResult.Success -> Result.success(result.data)
            is ApiCallResult.HttpError -> Result.failure(ApiHttpException(result.httpCode, result.message))
            is ApiCallResult.NetworkError -> Result.failure(result.throwable)
        }
    }

    override suspend fun getRecipientView(eventId: String): Result<RecipientViewResponseDto> {
        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.getRecipientView(eventId)
        }
        return when (result) {
            is ApiCallResult.Success -> Result.success(result.data)
            is ApiCallResult.HttpError -> Result.failure(ApiHttpException(result.httpCode, result.message))
            is ApiCallResult.NetworkError -> Result.failure(result.throwable)
        }
    }

    override suspend fun reportDelivery(
        eventId: String,
        recipientId: String,
        idempotencyKey: String,
        status: DeliveryReportStatus,
        channel: DeliveryReportChannel,
        errorCode: String?,
    ): Result<Unit> {
        val reportedAt = nowIsoProvider()
        if (eventId.startsWith(LOCAL_EVENT_PREFIX)) {
            sosOutbox.enqueueDeliveryReport(
                PendingDeliveryReport(
                    idempotencyKey = idempotencyKey,
                    sosEventId = eventId,
                    recipientId = recipientId,
                    status = status,
                    channel = channel,
                    reportedAtIso = reportedAt,
                    errorCode = errorCode,
                ),
            )
            sosOutbox.triggerSyncNow()
            return Result.success(Unit)
        }

        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.reportDelivery(
                eventId = eventId,
                recipientId = recipientId,
                idempotencyKey = idempotencyKey,
                body = ReportDeliveryRequestDto(
                    status = status.name,
                    channel = channel.name,
                    reportedAt = reportedAt,
                    errorCode = errorCode,
                ),
            )
        }
        return when (result) {
            is ApiCallResult.Success -> Result.success(Unit)
            is ApiCallResult.NetworkError -> {
                sosOutbox.enqueueDeliveryReport(
                    PendingDeliveryReport(
                        idempotencyKey = idempotencyKey,
                        sosEventId = eventId,
                        recipientId = recipientId,
                        status = status,
                        channel = channel,
                        reportedAtIso = reportedAt,
                        errorCode = errorCode,
                    ),
                )
                sosOutbox.triggerSyncNow()
                Result.success(Unit)
            }
            is ApiCallResult.HttpError -> {
                if (result.httpCode == 429 || result.httpCode in 500..599) {
                    sosOutbox.enqueueDeliveryReport(
                        PendingDeliveryReport(
                            idempotencyKey = idempotencyKey,
                            sosEventId = eventId,
                            recipientId = recipientId,
                            status = status,
                            channel = channel,
                            reportedAtIso = reportedAt,
                            errorCode = errorCode,
                        ),
                    )
                    sosOutbox.triggerSyncNow()
                    Result.success(Unit)
                } else {
                    Result.failure(ApiHttpException(result.httpCode, result.message))
                }
            }
        }
    }

    override suspend fun acknowledgeSos(
        eventId: String,
        idempotencyKey: String,
        note: String?,
    ): Result<AckSosResponseDto> {
        val ackAt = nowIsoProvider()
        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.acknowledgeSos(
                eventId = eventId,
                idempotencyKey = idempotencyKey,
                body = AckSosRequestDto(note = note, acknowledgedAt = ackAt),
            )
        }
        return when (result) {
            is ApiCallResult.Success -> Result.success(result.data)
            is ApiCallResult.NetworkError -> {
                sosOutbox.enqueueAck(
                    PendingAck(
                        idempotencyKey = idempotencyKey,
                        sosEventId = eventId,
                        note = note,
                        acknowledgedAtIso = ackAt,
                    ),
                )
                sosOutbox.triggerSyncNow()
                Result.success(
                    AckSosResponseDto(
                        sosEventId = eventId,
                        recipientId = "",
                        deliveryStatus = "ACKNOWLEDGED",
                        acknowledgedAt = ackAt,
                    ),
                )
            }
            is ApiCallResult.HttpError -> Result.failure(ApiHttpException(result.httpCode, result.message))
        }
    }

    override suspend fun updateFcmToken(deviceId: String, fcmToken: String): Result<Unit> {
        val updatedAt = nowIsoProvider()
        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.updateFcmToken(
                UpdateFcmTokenRequestDto(
                    deviceId = deviceId,
                    fcmToken = fcmToken,
                    appVersion = BuildConfig.VERSION_NAME,
                ),
            )
        }
        return when (result) {
            is ApiCallResult.Success -> Result.success(Unit)
            is ApiCallResult.NetworkError -> {
                sosOutbox.enqueueFcmTokenSync(
                    PendingFcmTokenSync(
                        fcmToken = fcmToken,
                        deviceId = deviceId,
                        updatedAtIso = updatedAt,
                    ),
                )
                sosOutbox.triggerSyncNow()
                Result.success(Unit)
            }
            is ApiCallResult.HttpError -> {
                if (result.httpCode == 401 || result.httpCode in 500..599) {
                    sosOutbox.enqueueFcmTokenSync(
                        PendingFcmTokenSync(
                            fcmToken = fcmToken,
                            deviceId = deviceId,
                            updatedAtIso = updatedAt,
                        ),
                    )
                    sosOutbox.triggerSyncNow()
                }
                Result.failure(ApiHttpException(result.httpCode, result.message))
            }
        }
    }

    override suspend fun fetchContacts(): Result<List<Contact>> {
        val result = executeWithBackoff(
            maxAttempts = 2,
            initialDelayMs = retryInitialDelayMs,
            delayFn = delayFn,
            parseErrorMessage = ::parseErrorEnvelope,
        ) {
            apiService.getContacts()
        }

        return when (result) {
            is ApiCallResult.Success -> Result.success(
                result.data.items.sortedBy { it.priority }.map { dto ->
                    Contact(
                        name = dto.name,
                        phone = dto.phone,
                        priority = dto.priority,
                        email = dto.email,
                        relation = dto.relation,
                        id = dto.id,
                    )
                },
            )
            is ApiCallResult.HttpError -> Result.failure(IllegalStateException(result.message))
            is ApiCallResult.NetworkError -> Result.failure(result.throwable)
        }
    }

    private suspend fun enqueueCreateOffline(
        params: CreateSosParams,
        safeContacts: List<Contact>,
        normalizedPhones: List<String>,
        reason: String,
    ): CreateSosOutcome.QueuedOffline {
        val localEventId = "$LOCAL_EVENT_PREFIX${UUID.randomUUID()}"
        val queuedId = sosOutbox.enqueueSosCreate(
            PendingSosCreate(
                idempotencyKey = params.idempotencyKey,
                localEventId = localEventId,
                emergencyType = params.emergencyType.name,
                message = params.message,
                recipientContactIds = safeContacts.map { it.id },
                recipientPhones = normalizedPhones,
                latitude = params.location?.latitude,
                longitude = params.location?.longitude,
                accuracyMeters = params.location?.accuracyMeters,
                address = params.location?.address,
                consentAtIso = params.locationConsentAtIso,
                isTestMode = params.isTestMode,
                createdAtIso = params.createdAtIso,
            ),
        )
        sosOutbox.triggerSyncNow()
        return CreateSosOutcome.QueuedOffline(
            localEventId = queuedId,
            idempotencyKey = params.idempotencyKey,
            reason = reason,
        )
    }

    private fun parseErrorEnvelope(raw: String?): Pair<String?, String?> {
        if (raw.isNullOrBlank()) return null to null
        val envelope = runCatching {
            json.decodeFromString(ApiErrorEnvelopeDto.serializer(), raw)
        }.getOrNull()
        val body = envelope?.error ?: return null to null
        return body.code to body.message
    }

    companion object {
        const val LOCAL_EVENT_PREFIX = "local-sos-"
    }
}

class ApiHttpException(
    val httpCode: Int,
    override val message: String,
) : Exception(message)
