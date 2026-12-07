package com.example.sossafe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class Contact(
    val name: String,
    val phone: String,
    val priority: Int,
    val email: String = "",
    val relation: String = "",
)

enum class EmergencyType(val label: String, val emoji: String) {
    FIRE("Cháy", "🔥"),
    CRIME("Tội phạm", "🚨"),
    ACCIDENT("Tai nạn", "🚗"),
    MEDICAL("Y tế", "➕"),
    DISASTER("Thiên tai", "🌊"),
    OTHER("Khác", "❗"),
}

enum class DeliveryStatus(val label: String) {
    SENDING("Đang gửi…"),
    RECEIVED("Đã nhận"),
    FAILED("Thất bại"),
}

data class SosRecord(
    val type: EmergencyType,
    val message: String,
    val address: String,
    val time: String,
    val received: Int,
    val total: Int,
    val sentByMe: Boolean,
)

/** Dữ liệu giả để dựng giao diện. Thay bằng dữ liệu thật (Room / API) sau. */
object MockData {
    const val USER_NAME = "Hải"
    const val ADDRESS = "135 Nguyễn Huệ, Quận 1, TP.HCM"

    // TODO: PIN thật phải được băm và lưu trong Android Keystore, không để hằng số.
    const val DEMO_PIN = "1234"

    val contacts = listOf(
        Contact("Mẹ", "0901234123", 1),
        Contact("Bố", "0902345456", 2),
        Contact("Anh Hai", "0903456789", 3),
    )

    val deliveries = listOf(
        "Mẹ" to DeliveryStatus.RECEIVED,
        "Bố" to DeliveryStatus.SENDING,
        "Anh Hai" to DeliveryStatus.FAILED,
    )

    val history = listOf(
        SosRecord(EmergencyType.ACCIDENT, "Cần hỗ trợ khẩn cấp ngay", "135 Nguyễn Huệ, Quận 1", "07/10 · 15:49", 3, 3, true),
        SosRecord(EmergencyType.MEDICAL, "Cần trợ giúp y tế", "135 Nguyễn Huệ, Quận 1", "07/10 · 15:35", 2, 3, true),
        SosRecord(EmergencyType.FIRE, "Bạn Minh cần giúp đỡ", "12 Lê Lợi, Quận 1", "05/10 · 21:10", 1, 1, false),
    )
}

/** State dùng chung giữa các màn hình. Khi làm thật nên chuyển sang ViewModel. */
class AppState {
    var testMode by mutableStateOf(true)
    var countdownSeconds by mutableIntStateOf(5)
    var selectedType by mutableStateOf<EmergencyType?>(null)
    val contacts = mutableStateListOf<Contact>().apply { addAll(MockData.contacts) }
}
