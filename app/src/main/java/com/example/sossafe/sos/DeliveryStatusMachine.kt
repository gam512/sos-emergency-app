package com.example.sossafe.sos

import androidx.compose.ui.graphics.Color
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.ui.theme.SosColors
import java.util.Locale

/**
 * Máy trạng thái chuyển đổi đơn điệu (không lùi trạng thái) cho [DeliveryStatus].
 *
 * ### Quy tắc nghiệp vụ cốt lõi (giả định kỹ thuật chờ đối chiếu nguyên văn SD11/SD17)
 * 1. **SENT ≠ DELIVERED ≠ ACKNOWLEDGED**:
 *    - [DeliveryStatus.SENT]: Thiết bị/hệ thống đã gửi đi thành công (`SmsManager` `sentIntent` hoặc backend gửi FCM).
 *      KHÔNG có nghĩa thiết bị người nhận đã nhận được hay người nhận đã đọc.
 *    - [DeliveryStatus.DELIVERED]: Đã chuyển phát tới thiết bị/nhà mạng (`SmsManager` `deliveryIntent`
 *      HOẶC đường dự phòng FCM data delivery ack khi `onMessageReceived` chạy trên máy người nhận).
 *    - [DeliveryStatus.ACKNOWLEDGED]: Duy nhất khi người nhận chủ động bấm xác nhận ("Tôi đang hỗ trợ")
 *      qua `POST /sos/{id}/ack`. Tuyệt đối KHÔNG tự nâng từ SENT/DELIVERED.
 * 2. **Không lùi trạng thái**: Khi nhận đồng thời callback SMS, FCM và polling, trạng thái luôn giữ mức tiến cao hơn
 *    (ví dụ đã `ACKNOWLEDGED` thì không bao giờ bị ghi đè ngược về `DELIVERED` hay `SENT`).
 */
object DeliveryStatusMachine {

    private val allowedTransitions: Map<DeliveryStatus, Set<DeliveryStatus>> = mapOf(
        DeliveryStatus.QUEUED to setOf(
            DeliveryStatus.SENDING,
            DeliveryStatus.SENT,
            DeliveryStatus.DELIVERED,
            DeliveryStatus.ACKNOWLEDGED,
            DeliveryStatus.FAILED,
        ),
        DeliveryStatus.SENDING to setOf(
            DeliveryStatus.SENT,
            DeliveryStatus.DELIVERED,
            DeliveryStatus.ACKNOWLEDGED,
            DeliveryStatus.FAILED,
        ),
        DeliveryStatus.SENT to setOf(
            DeliveryStatus.DELIVERED,
            DeliveryStatus.ACKNOWLEDGED,
            DeliveryStatus.FAILED,
        ),
        DeliveryStatus.DELIVERED to setOf(
            DeliveryStatus.ACKNOWLEDGED,
        ),
        DeliveryStatus.ACKNOWLEDGED to emptySet(),
        DeliveryStatus.FAILED to setOf(
            DeliveryStatus.QUEUED,
            DeliveryStatus.SENDING,
            DeliveryStatus.SENT,
            DeliveryStatus.DELIVERED,
            DeliveryStatus.ACKNOWLEDGED,
        ),
    )

    fun canTransition(from: DeliveryStatus, to: DeliveryStatus): Boolean {
        if (from == to) return true
        return allowedTransitions[from]?.contains(to) == true
    }

    /**
     * Hợp nhất an toàn giữa trạng thái hiện có và trạng thái mới tới từ SMS/FCM/API:
     * chỉ tiến lên nếu hợp lệ theo [allowedTransitions], ngược lại giữ nguyên [current].
     */
    fun mergeStatus(current: DeliveryStatus, incoming: DeliveryStatus): DeliveryStatus {
        return if (canTransition(current, incoming)) incoming else current
    }

    fun fromApiValue(raw: String?): DeliveryStatus = when (raw?.uppercase(Locale.US)) {
        "QUEUED" -> DeliveryStatus.QUEUED
        "SENDING" -> DeliveryStatus.SENDING
        "SENT" -> DeliveryStatus.SENT
        "DELIVERED" -> DeliveryStatus.DELIVERED
        "ACKNOWLEDGED" -> DeliveryStatus.ACKNOWLEDGED
        "FAILED" -> DeliveryStatus.FAILED
        else -> DeliveryStatus.QUEUED
    }

    fun displayLabel(status: DeliveryStatus, hasAccount: Boolean): String = when (status) {
        DeliveryStatus.QUEUED -> "Chờ gửi"
        DeliveryStatus.SENDING -> "Đang gửi…"
        DeliveryStatus.SENT -> if (hasAccount) "Đã gửi" else "Đã gửi (SMS)"
        DeliveryStatus.DELIVERED -> "Đã chuyển phát"
        DeliveryStatus.ACKNOWLEDGED -> "Đã xác nhận"
        DeliveryStatus.FAILED -> "Thất bại"
    }
}

fun DeliveryStatus.chipColors(): Pair<Color, Color> = when (this) {
    DeliveryStatus.QUEUED -> SosColors.Muted to SosColors.Field
    DeliveryStatus.SENDING -> SosColors.Orange to SosColors.OrangeSoft
    DeliveryStatus.SENT -> SosColors.Blue to SosColors.BlueSoft
    DeliveryStatus.DELIVERED -> SosColors.Navy to SosColors.BlueSoft
    DeliveryStatus.ACKNOWLEDGED -> SosColors.Green to SosColors.GreenSoft
    DeliveryStatus.FAILED -> SosColors.RedText to SosColors.RedSoft
}
