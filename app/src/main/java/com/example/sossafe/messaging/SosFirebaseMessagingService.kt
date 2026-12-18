package com.example.sossafe.messaging

import android.content.Context
import com.example.sossafe.EmergencyType
import com.example.sossafe.SosApplication
import com.example.sossafe.core.contract.DeliveryReportChannel
import com.example.sossafe.core.contract.DeliveryReportStatus
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Dịch vụ nhận FCM data-only message cho luồng SOS (hoạt động cả khi app foreground, background và killed).
 *
 * - [onNewToken]: Đẩy token mới lên `PUT /devices/fcm-token` (hoặc `SosOutbox` khi offline).
 * - [onMessageReceived]:
 *   1. `SOS_ALERT`: Hiển thị thông báo ưu tiên cao (bấm mở thẳng `receiver/{id}`), đồng thời
 *      gửi **FCM delivery ack** (`status = DELIVERED`, `channel = FCM`) lên backend — đây là
 *      đường dự phòng quan trọng khi nhà mạng không trả SMS delivery report.
 *   2. `SOS_STATUS_UPDATED`: Phát sự kiện lên [SosRealtimeBus] để máy người gửi làm mới trạng thái ngay.
 *   3. `SOS_ENDED`: Phát sự kiện kết thúc lên [SosRealtimeBus] và cập nhật thông báo trên máy người nhận.
 */
class SosFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = application as? SosApplication ?: return
        val deviceId = getOrCreateDeviceId(applicationContext)
        serviceScope.launch {
            app.container.sosRepository.updateFcmToken(
                deviceId = deviceId,
                fcmToken = token,
            )
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        if (data.isEmpty()) return

        val app = application as? SosApplication ?: return
        val container = app.container

        val eventType = data[KEY_EVENT_TYPE].orEmpty()
        val sosEventId = data[KEY_SOS_EVENT_ID].orEmpty()
        if (sosEventId.isBlank()) return

        when (eventType) {
            EVENT_SOS_ALERT -> {
                val senderName = data[KEY_SENDER_NAME].orEmpty().ifBlank { "Người thân" }
                val emergencyType = parseEmergencyType(data[KEY_EMERGENCY_TYPE])
                val alertMessage = data[KEY_MESSAGE].orEmpty().ifBlank { "Đang cần hỗ trợ khẩn cấp!" }
                val recipientId = data[KEY_RECIPIENT_ID].orEmpty()

                container.sosNotificationHelper.showIncomingSosAlert(
                    sosEventId = sosEventId,
                    senderName = senderName,
                    emergencyLabel = "${emergencyType.emoji} ${emergencyType.label}",
                    message = alertMessage,
                )

                // Đường dự phòng DELIVERED qua FCM data ack (không phụ thuộc delivery report nhà mạng SMS)
                if (recipientId.isNotBlank()) {
                    serviceScope.launch {
                        container.sosRepository.reportDelivery(
                            eventId = sosEventId,
                            recipientId = recipientId,
                            idempotencyKey = "fcm-delivered-$sosEventId-$recipientId",
                            status = DeliveryReportStatus.DELIVERED,
                            channel = DeliveryReportChannel.FCM,
                            errorCode = null,
                        )
                    }
                }
            }

            EVENT_SOS_STATUS_UPDATED -> {
                container.sosRealtimeBus.emit(
                    SosRealtimeEvent.RemoteRefreshRequested(
                        sosEventId = sosEventId,
                        eventType = eventType,
                    ),
                )
            }

            EVENT_SOS_ENDED -> {
                val senderName = data[KEY_SENDER_NAME].orEmpty().ifBlank { "Người thân" }
                container.sosNotificationHelper.showSosEndedNotice(
                    sosEventId = sosEventId,
                    senderName = senderName,
                )
                container.sosRealtimeBus.emit(
                    SosRealtimeEvent.RemoteRefreshRequested(
                        sosEventId = sosEventId,
                        eventType = eventType,
                    ),
                )
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun parseEmergencyType(raw: String?): EmergencyType =
        EmergencyType.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: EmergencyType.OTHER

    companion object {
        const val KEY_EVENT_TYPE = "eventType"
        const val KEY_SOS_EVENT_ID = "sosEventId"
        const val KEY_RECIPIENT_ID = "recipientId"
        const val KEY_SENDER_NAME = "senderName"
        const val KEY_EMERGENCY_TYPE = "emergencyType"
        const val KEY_MESSAGE = "message"

        const val EVENT_SOS_ALERT = "SOS_ALERT"
        const val EVENT_SOS_STATUS_UPDATED = "SOS_STATUS_UPDATED"
        const val EVENT_SOS_ENDED = "SOS_ENDED"

        private const val PREFS_DEVICE = "sossafe_device_installation"
        private const val KEY_DEVICE_ID = "installation_device_id"

        fun getOrCreateDeviceId(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_DEVICE, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val generated = "android-${UUID.randomUUID()}"
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            return generated
        }
    }
}
