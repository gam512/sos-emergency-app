package com.example.sossafe.core.contract

/**
 * Kênh dùng để báo cáo trạng thái gửi/chuyển phát từ thiết bị lên backend.
 * - [SMS]: Báo từ SmsManager (sentIntent / deliveryIntent).
 * - [FCM]: Đường dự phòng khi nhà mạng không trả SMS delivery report;
 *   máy người nhận báo DELIVERED ngay khi nhận data message ở onMessageReceived.
 */
enum class DeliveryReportChannel {
    SMS,
    FCM,
}

/**
 * Trạng thái giao nhận mà thiết bị được phép báo cáo lên server (khác với ACKNOWLEDGED
 * vốn chỉ được tạo khi người nhận bấm xác nhận chủ động qua POST /sos/{id}/ack).
 */
enum class DeliveryReportStatus {
    SENT,
    DELIVERED,
}

/**
 * Yêu cầu tạo sự kiện SOS được đẩy vào hàng đợi offline khi mất mạng.
 * Vũ Bảo lưu bảng Room theo [idempotencyKey] (unique) để tránh gửi trùng khi WorkManager retry.
 */
data class PendingSosCreate(
    val idempotencyKey: String,
    val localEventId: String,
    val emergencyType: String,
    val message: String,
    val recipientContactIds: List<String>,
    val recipientPhones: List<String>,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val address: String? = null,
    val consentAtIso: String? = null,
    val isTestMode: Boolean = false,
    val createdAtIso: String,
)

/**
 * Yêu cầu kết thúc sự kiện SOS khi mất mạng.
 * Nếu [sosEventId] là [PendingSosCreate.localEventId], tầng sync cần ánh xạ sang serverEventId trước khi gửi.
 */
data class PendingSosEnd(
    val idempotencyKey: String,
    val sosEventId: String,
    val reason: String,
    val endedAtIso: String,
)

/**
 * Một điểm tọa độ GPS thu thập trong phiên SOS (chỉ thu khi có đồng ý của người dùng).
 */
data class LocationSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null,
    val batteryPercent: Int? = null,
    val recordedAtIso: String,
)

/**
 * Lô (batch) vị trí cần đồng bộ lên server theo thứ tự thời gian.
 */
data class PendingLocationBatch(
    val idempotencyKey: String,
    val sosEventId: String,
    val samples: List<LocationSample>,
    val enqueuedAtIso: String,
)

/**
 * Xác nhận chủ động của người nhận ("Đã nhận được / Tôi đang hỗ trợ") khi người nhận mất mạng tạm thời.
 */
data class PendingAck(
    val idempotencyKey: String,
    val sosEventId: String,
    val note: String? = null,
    val acknowledgedAtIso: String,
)

/**
 * Báo cáo SENT hoặc DELIVERED (qua SMS hoặc đường dự phòng FCM data ack) cần đẩy lên backend.
 */
data class PendingDeliveryReport(
    val idempotencyKey: String,
    val sosEventId: String,
    val recipientId: String,
    val status: DeliveryReportStatus,
    val channel: DeliveryReportChannel,
    val reportedAtIso: String,
    val errorCode: String? = null,
)

/**
 * Yêu cầu đồng bộ FCM registration token lên backend khi mất mạng lúc [onNewToken].
 */
data class PendingFcmTokenSync(
    val fcmToken: String,
    val deviceId: String,
    val updatedAtIso: String,
)

/**
 * Ảnh chụp nhanh (snapshot) trạng thái hàng đợi offline phục vụ UI và kiểm thử.
 */
data class OutboxSnapshot(
    val pendingCreates: List<PendingSosCreate> = emptyList(),
    val pendingEnds: List<PendingSosEnd> = emptyList(),
    val pendingLocationBatches: List<PendingLocationBatch> = emptyList(),
    val pendingAcks: List<PendingAck> = emptyList(),
    val pendingDeliveryReports: List<PendingDeliveryReport> = emptyList(),
    val pendingFcmTokens: List<PendingFcmTokenSync> = emptyList(),
) {
    val totalPendingCount: Int
        get() = pendingCreates.size +
            pendingEnds.size +
            pendingLocationBatches.size +
            pendingAcks.size +
            pendingDeliveryReports.size +
            pendingFcmTokens.size
}
