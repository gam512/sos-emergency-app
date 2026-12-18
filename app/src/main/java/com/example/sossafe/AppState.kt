package com.example.sossafe

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID
import com.example.sossafe.data.remote.UserProfileDto

/**
 * Liên hệ khẩn cấp.
 * Lưu ý đồng bộ với Hồng Gấm & Vũ Bảo: trường [id] dạng chuỗi (UUID/server ID)
 * ảnh hưởng trực tiếp tới khóa chính bảng Room và schema MySQL.
 */
data class Contact(
    val name: String,
    val phone: String,
    val priority: Int,
    val email: String = "",
    val relation: String = "",
    val id: String = UUID.randomUUID().toString(),
)

enum class EmergencyType(val label: String, val emoji: String) {
    FIRE("Cháy", "🔥"),
    CRIME("Tội phạm", "🚨"),
    ACCIDENT("Tai nạn", "🚗"),
    MEDICAL("Y tế", "➕"),
    DISASTER("Thiên tai", "🌊"),
    OTHER("Khác", "❗"),
}

/**
 * Trạng thái giao nhận cho từng người nhận trong sự kiện SOS.
 * - Mở rộng từ bản mock cũ (`SENDING`, `RECEIVED`, `FAILED`) thành 6 trạng thái kỹ thuật chuẩn;
 *   giá trị `RECEIVED` cũ được chuyển thành [ACKNOWLEDGED] (chỉ khi người nhận chủ động xác nhận).
 * - Ghi chú giả định: ánh xạ chính thức với tài liệu SD11 / SD17 của nhóm sẽ đối chiếu khi có nguyên văn.
 */
enum class DeliveryStatus(val label: String) {
    QUEUED("Chờ gửi"),
    SENDING("Đang gửi…"),
    SENT("Đã gửi"),
    DELIVERED("Đã chuyển phát"),
    ACKNOWLEDGED("Đã xác nhận"),
    FAILED("Thất bại"),
}

/**
 * Bản ghi lịch sử SOS.
 * Lưu ý đồng bộ với Hồng Gấm & Vũ Bảo: trường [id] dạng chuỗi dùng cho route `sos_detail/{id}`
 * và khóa chính Room / MySQL.
 */
data class SosRecord(
    val type: EmergencyType,
    val message: String,
    val address: String,
    val time: String,
    val received: Int,
    val total: Int,
    val sentByMe: Boolean,
    val id: String = UUID.randomUUID().toString(),
)

/** Dữ liệu giả để dựng giao diện. Thay bằng dữ liệu thật (Room / API) sau. */
object MockData {
    const val USER_NAME = "Hải"
    const val ADDRESS = "135 Nguyễn Huệ, Quận 1, TP.HCM"

    // TODO: PIN thật phải được băm và lưu trong Android Keystore, không để hằng số.
    const val DEMO_PIN = "1234"

    val contacts = listOf(
        Contact(name = "Mẹ", phone = "0901234123", priority = 1, id = "contact-1"),
        Contact(name = "Bố", phone = "0902345456", priority = 2, id = "contact-2"),
        Contact(name = "Anh Hai", phone = "0903456789", priority = 3, id = "contact-3"),
    )

    val deliveries = listOf(
        "Mẹ" to DeliveryStatus.ACKNOWLEDGED,
        "Bố" to DeliveryStatus.SENT,
        "Anh Hai" to DeliveryStatus.FAILED,
    )

    val history = listOf(
        SosRecord(
            type = EmergencyType.ACCIDENT,
            message = "Cần hỗ trợ khẩn cấp ngay",
            address = "135 Nguyễn Huệ, Quận 1",
            time = "07/10 · 15:49",
            received = 3,
            total = 3,
            sentByMe = true,
            id = "sos-hist-1",
        ),
        SosRecord(
            type = EmergencyType.MEDICAL,
            message = "Cần trợ giúp y tế",
            address = "135 Nguyễn Huệ, Quận 1",
            time = "07/10 · 15:35",
            received = 2,
            total = 3,
            sentByMe = true,
            id = "sos-hist-2",
        ),
        SosRecord(
            type = EmergencyType.FIRE,
            message = "Bạn Minh cần giúp đỡ",
            address = "12 Lê Lợi, Quận 1",
            time = "05/10 · 21:10",
            received = 1,
            total = 1,
            sentByMe = false,
            id = "sos-hist-3",
        ),
    )
}

/** State dùng chung giữa các màn hình. Khi làm thật sẽ chuyển dần logic sang ViewModel. */
class AppState {
    var userProfile by mutableStateOf<UserProfileDto?>(null)
    var profileLoading by mutableStateOf(false)
    var profileError by mutableStateOf<String?>(null)
    var testMode by mutableStateOf(BuildConfig.TEST_MODE_DEFAULT)
    var countdownSeconds by mutableIntStateOf(5)
    var selectedType by mutableStateOf<EmergencyType?>(null)
    val contacts = mutableStateListOf<Contact>().apply { addAll(MockData.contacts) }
    val selectedRecipientIds = mutableStateListOf<String>().apply {
        addAll(MockData.contacts.map { it.id })
    }

    fun isRecipientSelected(contactId: String): Boolean =
        selectedRecipientIds.isEmpty() || contactId in selectedRecipientIds

    fun toggleRecipient(contactId: String) {
        if (selectedRecipientIds.isEmpty()) {
            selectedRecipientIds.addAll(contacts.map { it.id })
        }
        if (contactId in selectedRecipientIds) {
            if (selectedRecipientIds.size > 1) {
                selectedRecipientIds.remove(contactId)
            }
        } else {
            selectedRecipientIds.add(contactId)
        }
    }

    fun selectedContacts(): List<Contact> {
        val selected = contacts.filter { it.id in selectedRecipientIds }
        return if (selected.isNotEmpty()) selected else contacts.toList()
    }
}
