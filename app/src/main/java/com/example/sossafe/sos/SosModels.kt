package com.example.sossafe.sos

import android.content.Intent
import com.example.sossafe.BuildConfig
import com.example.sossafe.Contact
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.EmergencyType
import com.example.sossafe.core.safety.EmergencyNumberGuard
import com.example.sossafe.data.remote.SosRecipientDto
import com.example.sossafe.ui.components.maskPhone
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Các trạng thái trong máy trạng thái của một phiên SOS.
 */
enum class SosEventPhase {
    IDLE,
    CREATING,
    ACTIVE,
    ENDING,
    ENDED,
    FAILED,
    QUEUED_OFFLINE,
}

/**
 * Bảng chuyển trạng thái hợp lệ cho máy trạng thái sự kiện SOS.
 * Đảm bảo không xảy ra chuyển đổi bất hợp lệ khi thao tác bấm trùng hoặc callback trả về trễ.
 */
object SosPhaseMachine {
    private val allowedTransitions: Map<SosEventPhase, Set<SosEventPhase>> = mapOf(
        SosEventPhase.IDLE to setOf(
            SosEventPhase.CREATING,
        ),
        SosEventPhase.CREATING to setOf(
            SosEventPhase.ACTIVE,
            SosEventPhase.QUEUED_OFFLINE,
            SosEventPhase.FAILED,
            SosEventPhase.IDLE,
        ),
        SosEventPhase.ACTIVE to setOf(
            SosEventPhase.ENDING,
            SosEventPhase.ENDED,
        ),
        SosEventPhase.QUEUED_OFFLINE to setOf(
            SosEventPhase.ACTIVE,
            SosEventPhase.ENDING,
            SosEventPhase.ENDED,
            SosEventPhase.IDLE,
        ),
        SosEventPhase.ENDING to setOf(
            SosEventPhase.ENDED,
            SosEventPhase.QUEUED_OFFLINE,
            SosEventPhase.FAILED,
            SosEventPhase.ACTIVE,
        ),
        SosEventPhase.ENDED to setOf(
            SosEventPhase.IDLE,
            SosEventPhase.CREATING,
        ),
        SosEventPhase.FAILED to setOf(
            SosEventPhase.CREATING,
            SosEventPhase.QUEUED_OFFLINE,
            SosEventPhase.IDLE,
        ),
    )

    fun canTransition(from: SosEventPhase, to: SosEventPhase): Boolean {
        if (from == to) return true
        return allowedTransitions[from]?.contains(to) == true
    }

    fun transition(from: SosEventPhase, to: SosEventPhase): SosEventPhase {
        check(canTransition(from, to)) {
            "Chuyển trạng thái SOS không hợp lệ: $from -> $to"
        }
        return to
    }
}

/**
 * Trạng thái từng người nhận hiển thị trên UI.
 * Quy tắc an toàn: KHÔNG bao giờ gán [DeliveryStatus.ACKNOWLEDGED] chỉ vì `SENT` hay `DELIVERED` thành công;
 * chỉ gán khi server xác nhận `ACKNOWLEDGED` từ thao tác chủ động của người nhận.
 */
data class SosRecipientUi(
    val recipientId: String,
    val contactId: String,
    val name: String,
    val phoneMasked: String,
    val phoneE164: String,
    val hasAccount: Boolean,
    val canAck: Boolean,
    val status: DeliveryStatus,
    val statusLabel: String,
    val rawStatus: String,
    val deliveryChannel: String? = null,
)

data class SosSessionUiState(
    val phase: SosEventPhase = SosEventPhase.IDLE,
    val eventId: String? = null,
    val localEventId: String? = null,
    val idempotencyKey: String? = null,
    val emergencyType: EmergencyType = EmergencyType.OTHER,
    val message: String = "",
    val otpCode: String? = null,
    val isTestMode: Boolean = BuildConfig.TEST_MODE_DEFAULT,
    val recipients: List<SosRecipientUi> = emptyList(),
    val isQueuedOffline: Boolean = false,
    val pendingOutboxCount: Int = 0,
    val errorMessage: String? = null,
    val smsNotice: String? = null,
    val smsFallbackIntent: Intent? = null,
    val authRequired: Boolean = false,
    val createdAtIso: String? = null,
    val endedAtIso: String? = null,
) {
    val activeEventId: String?
        get() = eventId ?: localEventId

    val isLoading: Boolean
        get() = phase == SosEventPhase.CREATING || phase == SosEventPhase.ENDING
}

internal fun SosRecipientDto.toUiModel(): SosRecipientUi {
    val normalizedRaw = deliveryStatus.uppercase(Locale.US)
    val mappedStatus = DeliveryStatusMachine.fromApiValue(normalizedRaw)
    val label = DeliveryStatusMachine.displayLabel(mappedStatus, hasAccount)
    return SosRecipientUi(
        recipientId = recipientId,
        contactId = contactId,
        name = name,
        phoneMasked = maskPhone(phoneE164),
        phoneE164 = phoneE164,
        hasAccount = hasAccount,
        canAck = canAck,
        status = mappedStatus,
        statusLabel = label,
        rawStatus = normalizedRaw,
        deliveryChannel = deliveryChannel,
    )
}

internal fun Contact.toPendingRecipientUi(isOffline: Boolean): SosRecipientUi {
    val normalized = EmergencyNumberGuard.normalizePhoneE164(phone)
    val status = if (isOffline) DeliveryStatus.QUEUED else DeliveryStatus.SENDING
    return SosRecipientUi(
        recipientId = id,
        contactId = id,
        name = name,
        phoneMasked = maskPhone(phone),
        phoneE164 = normalized,
        hasAccount = false,
        canAck = false,
        status = status,
        statusLabel = if (isOffline) "Chờ mạng" else status.label,
        rawStatus = status.name,
    )
}

/**
 * Tạo chuỗi thời gian chuẩn ISO-8601 UTC tương thích từ minSdk 24 (không cần java.time desugaring).
 */
fun formatUtcIsoNow(epochMs: Long = System.currentTimeMillis()): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return formatter.format(Date(epochMs))
}
