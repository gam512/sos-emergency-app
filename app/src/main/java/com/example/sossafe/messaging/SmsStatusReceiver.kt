package com.example.sossafe.messaging

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.SosApplication
import com.example.sossafe.core.contract.DeliveryReportChannel
import com.example.sossafe.core.contract.DeliveryReportStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Nhận phản hồi `sentIntent` và `deliveryIntent` từ [SmsManager].
 *
 * - Khai báo trong Manifest với `android:exported="false"` và gọi bằng explicit component Intent
 *   để tuân thủ chặt chuẩn bảo mật Android 14+ và vẫn nhận được delivery report khi UI đang nền.
 * - Lưu ý thực tế (điều chỉnh #5): Một số nhà mạng Việt Nam không trả `ACTION_SMS_DELIVERED`.
 *   Khi đó, trạng thái `DELIVERED` sẽ được bổ sung bằng đường dự phòng FCM data delivery ack
 *   từ [SosFirebaseMessagingService] trên thiết bị người nhận.
 */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val sosEventId = intent.getStringExtra(EXTRA_SOS_EVENT_ID) ?: return
        val recipientId = intent.getStringExtra(EXTRA_RECIPIENT_ID) ?: return
        val partIndex = intent.getIntExtra(EXTRA_PART_INDEX, 0)
        val totalParts = intent.getIntExtra(EXTRA_TOTAL_PARTS, 1)

        // Chỉ báo 1 lần ở mảnh cuối đối với tin multipart (hoặc ngay lập tức nếu bất kỳ mảnh nào lỗi)
        val isSuccess = resultCode == Activity.RESULT_OK
        if (isSuccess && partIndex < totalParts - 1) return

        val app = context.applicationContext as? SosApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                when (action) {
                    ACTION_SMS_SENT -> {
                        if (isSuccess) {
                            container.sosRealtimeBus.emit(
                                SosRealtimeEvent.RecipientStatusUpdated(
                                    sosEventId = sosEventId,
                                    recipientId = recipientId,
                                    status = DeliveryStatus.SENT,
                                    channel = DeliveryReportChannel.SMS,
                                ),
                            )
                            container.sosRepository.reportDelivery(
                                eventId = sosEventId,
                                recipientId = recipientId,
                                idempotencyKey = UUID.randomUUID().toString(),
                                status = DeliveryReportStatus.SENT,
                                channel = DeliveryReportChannel.SMS,
                                errorCode = null,
                            )
                        } else {
                            container.sosRealtimeBus.emit(
                                SosRealtimeEvent.RecipientStatusUpdated(
                                    sosEventId = sosEventId,
                                    recipientId = recipientId,
                                    status = DeliveryStatus.FAILED,
                                    channel = DeliveryReportChannel.SMS,
                                ),
                            )
                            // Ghi nhận lỗi gửi SMS (không nâng lên SENT hay DELIVERED)
                            val errorName = smsErrorCodeName(resultCode)
                            if (errorName.isNotEmpty()) {
                                // Không gọi reportDelivery(SENT) khi thất bại; lỗi đã hiển thị cục bộ trên UI.
                            }
                        }
                    }

                    ACTION_SMS_DELIVERED -> {
                        if (isSuccess) {
                            container.sosRealtimeBus.emit(
                                SosRealtimeEvent.RecipientStatusUpdated(
                                    sosEventId = sosEventId,
                                    recipientId = recipientId,
                                    status = DeliveryStatus.DELIVERED,
                                    channel = DeliveryReportChannel.SMS,
                                ),
                            )
                            container.sosRepository.reportDelivery(
                                eventId = sosEventId,
                                recipientId = recipientId,
                                idempotencyKey = UUID.randomUUID().toString(),
                                status = DeliveryReportStatus.DELIVERED,
                                channel = DeliveryReportChannel.SMS,
                                errorCode = null,
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun smsErrorCodeName(code: Int): String = when (code) {
        SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "SMS_GENERIC_FAILURE"
        SmsManager.RESULT_ERROR_NO_SERVICE -> "SMS_NO_SERVICE"
        SmsManager.RESULT_ERROR_NULL_PDU -> "SMS_NULL_PDU"
        SmsManager.RESULT_ERROR_RADIO_OFF -> "SMS_RADIO_OFF"
        else -> "SMS_ERROR_$code"
    }

    companion object {
        const val ACTION_SMS_SENT = "com.example.sossafe.messaging.ACTION_SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.example.sossafe.messaging.ACTION_SMS_DELIVERED"

        const val EXTRA_SOS_EVENT_ID = "extra_sos_event_id"
        const val EXTRA_RECIPIENT_ID = "extra_recipient_id"
        const val EXTRA_PART_INDEX = "extra_part_index"
        const val EXTRA_TOTAL_PARTS = "extra_total_parts"
    }
}
