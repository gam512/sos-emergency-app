package com.example.sossafe.messaging

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import com.example.sossafe.EmergencyType
import com.example.sossafe.core.contract.PermissionGate
import com.example.sossafe.core.safety.EmergencyNumberGuard
import com.example.sossafe.core.safety.PhoneGuardDecision
import com.example.sossafe.data.remote.SosLocationDto
import com.example.sossafe.sos.SosRecipientUi
import java.util.Locale

sealed interface SmsDispatchOutcome {
    /** Đang ở TEST MODE: không gửi SMS thật, không mở trình tin nhắn tới số thật. */
    data class SimulatedTestMode(val message: String) : SmsDispatchOutcome

    /** Đã đẩy SMS tự động qua [SmsManager] kèm sentIntent & deliveryIntent. */
    data class DispatchedViaSmsManager(
        val sentCount: Int,
        val skippedCount: Int,
        val notice: String,
    ) : SmsDispatchOutcome

    /** Thiếu quyền `SEND_SMS` hoặc thiết bị không có telephony → trả về Intent `ACTION_SENDTO` dự phòng. */
    data class FallbackIntentRequired(
        val intent: Intent?,
        val notice: String,
    ) : SmsDispatchOutcome

    /** Không có người nhận hợp lệ sau khi lọc qua [EmergencyNumberGuard]. */
    data class NothingToSend(val notice: String) : SmsDispatchOutcome
}

/**
 * Gửi SMS cảnh báo SOS theo chiến lược 2 tầng:
 * - **Phương án chính**: [SmsManager.sendMultipartTextMessage] khi có quyền `SEND_SMS` và thiết bị hỗ trợ telephony,
 *   gắn `sentIntent` + `deliveryIntent` (`FLAG_IMMUTABLE`, explicit [SmsStatusReceiver]) để phân biệt `SENT` vs `DELIVERED`.
 * - **Phương án dự phòng**: `Intent(Intent.ACTION_SENDTO, smsto:...)` khi chưa cấp quyền `SEND_SMS` hoặc thiết bị không hỗ trợ.
 * - **Bảo vệ an toàn**: Mọi số đều qua [EmergencyNumberGuard] (chặn tuyệt đối 113/114/115 ở mọi chế độ; chặn toàn bộ trong TEST MODE).
 * - *Lưu ý Google Play*: App đồ án cài APK trực tiếp dùng `SEND_SMS`; nếu sau này publish Google Play cần nộp biểu mẫu SMS Permission Declaration hoặc chuyển hoàn toàn sang FCM + `ACTION_SENDTO`.
 */
class SosSmsSender(
    private val context: Context,
    private val permissionGate: PermissionGate,
) {
    fun dispatchSosSms(
        sosEventId: String,
        emergencyType: EmergencyType,
        message: String,
        recipients: List<SosRecipientUi>,
        location: SosLocationDto?,
        otpCode: String?,
        isTestMode: Boolean,
    ): SmsDispatchOutcome {
        if (isTestMode) {
            return SmsDispatchOutcome.SimulatedTestMode(
                "Chế độ thử nghiệm: không gửi SMS thật tới ${recipients.size} liên hệ.",
            )
        }

        val allowedRecipients = mutableListOf<Pair<SosRecipientUi, String>>()
        var blockedCount = 0
        recipients.forEach { recipient ->
            when (
                val decision = EmergencyNumberGuard.evaluateSmsTarget(
                    rawPhone = recipient.phoneE164,
                    isTestMode = false,
                )
            ) {
                is PhoneGuardDecision.Allowed -> allowedRecipients += recipient to decision.normalizedNumber
                is PhoneGuardDecision.Blocked -> blockedCount++
            }
        }

        if (allowedRecipients.isEmpty()) {
            return SmsDispatchOutcome.NothingToSend(
                if (blockedCount > 0) {
                    "Đã chặn số khẩn cấp/không hợp lệ khỏi luồng gửi SMS tự động."
                } else {
                    "Không có số điện thoại hợp lệ để gửi SMS."
                },
            )
        }

        val smsBody = buildSosSmsBody(
            sosEventId = sosEventId,
            emergencyType = emergencyType,
            message = message,
            location = location,
            otpCode = otpCode,
        )

        val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        val smsManager = resolveSmsManager()
        if (!permissionGate.hasSendSmsPermission() || !hasTelephony || smsManager == null) {
            val fallbackIntent = buildSendToIntent(
                phones = allowedRecipients.map { it.second },
                body = smsBody,
            )
            val reason = when {
                !permissionGate.hasSendSmsPermission() ->
                    "Chưa cấp quyền SMS – bạn có thể bấm nút bên dưới để mở ứng dụng Tin nhắn gửi thủ công (FCM vẫn hoạt động)."
                else ->
                    "Thiết bị không hỗ trợ gửi SMS trực tiếp – chỉ dùng FCM hoặc mở ứng dụng Tin nhắn."
            }
            return SmsDispatchOutcome.FallbackIntentRequired(
                intent = fallbackIntent,
                notice = reason,
            )
        }

        var dispatched = 0
        allowedRecipients.forEachIndexed { index, (recipient, phoneE164) ->
            val parts = smsManager.divideMessage(smsBody)
            val sentIntents = ArrayList<PendingIntent>(parts.size)
            val deliveryIntents = ArrayList<PendingIntent>(parts.size)

            for (partIndex in parts.indices) {
                val baseReqCode = (sosEventId.hashCode() * 31) + (index * 17) + partIndex
                val sentIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                    action = SmsStatusReceiver.ACTION_SMS_SENT
                    putExtra(SmsStatusReceiver.EXTRA_SOS_EVENT_ID, sosEventId)
                    putExtra(SmsStatusReceiver.EXTRA_RECIPIENT_ID, recipient.recipientId)
                    putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, partIndex)
                    putExtra(SmsStatusReceiver.EXTRA_TOTAL_PARTS, parts.size)
                }
                val deliveryIntent = Intent(context, SmsStatusReceiver::class.java).apply {
                    action = SmsStatusReceiver.ACTION_SMS_DELIVERED
                    putExtra(SmsStatusReceiver.EXTRA_SOS_EVENT_ID, sosEventId)
                    putExtra(SmsStatusReceiver.EXTRA_RECIPIENT_ID, recipient.recipientId)
                    putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, partIndex)
                    putExtra(SmsStatusReceiver.EXTRA_TOTAL_PARTS, parts.size)
                }

                sentIntents.add(
                    PendingIntent.getBroadcast(
                        context,
                        baseReqCode,
                        sentIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                deliveryIntents.add(
                    PendingIntent.getBroadcast(
                        context,
                        baseReqCode + 100_000,
                        deliveryIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }

            runCatching {
                smsManager.sendMultipartTextMessage(
                    phoneE164,
                    null,
                    parts,
                    sentIntents,
                    deliveryIntents,
                )
                dispatched++
            }
        }

        return if (dispatched > 0) {
            SmsDispatchOutcome.DispatchedViaSmsManager(
                sentCount = dispatched,
                skippedCount = blockedCount + (allowedRecipients.size - dispatched),
                notice = "Đã chuyển $dispatched SMS tới hệ thống gửi tin (đang chờ xác nhận SENT/DELIVERED).",
            )
        } else {
            SmsDispatchOutcome.FallbackIntentRequired(
                intent = buildSendToIntent(allowedRecipients.map { it.second }, smsBody),
                notice = "Không thể gửi SMS tự động. Bạn có thể gửi thủ công qua ứng dụng Tin nhắn.",
            )
        }
    }

    private fun resolveSmsManager(): SmsManager? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
    }.getOrNull()

    companion object {
        /**
         * Dựng nội dung SMS ngắn gọn (tránh mất dữ liệu khi chia mảnh).
         * Chỉ đính kèm tọa độ nếu người dùng đã đồng ý chia sẻ vị trí ([location] != null).
         */
        fun buildSosSmsBody(
            sosEventId: String,
            emergencyType: EmergencyType,
            message: String,
            location: SosLocationDto?,
            otpCode: String?,
        ): String = buildString {
            append("[SOS SAFE] ")
            append(emergencyType.label.uppercase(Locale.getDefault()))
            append(": ")
            append(message.take(90))
            if (location != null) {
                append("\nVi tri: https://maps.google.com/?q=")
                append(String.format(Locale.US, "%.6f,%.6f", location.latitude, location.longitude))
            }
            if (!otpCode.isNullOrBlank()) {
                append("\nMa OTP: ")
                append(otpCode)
            }
            append("\nXem chi tiet: https://sossafe.app/sos/")
            append(sosEventId)
        }

        fun buildSendToIntent(phones: List<String>, body: String): Intent? {
            if (phones.isEmpty()) return null
            val joined = phones.joinToString(";")
            return Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$joined")).apply {
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
