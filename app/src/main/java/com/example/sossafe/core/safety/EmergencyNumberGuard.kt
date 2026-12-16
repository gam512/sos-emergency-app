package com.example.sossafe.core.safety

/**
 * Lý do chặn gọi/gửi SMS để UI hiển thị thông báo minh bạch cho người dùng.
 */
enum class GuardBlockReason(val userMessage: String) {
    EMERGENCY_NUMBER_FORBIDDEN(
        "Không được phép gửi SMS hoặc gọi thử nghiệm tới số khẩn cấp thật (113, 114, 115...).",
    ),
    TEST_MODE_BLOCKED(
        "Chế độ thử nghiệm đang bật – đã chặn gửi SMS và gọi số thật.",
    ),
    INVALID_PHONE_NUMBER(
        "Số điện thoại không hợp lệ.",
    ),
}

sealed interface PhoneGuardDecision {
    data class Allowed(val normalizedNumber: String) : PhoneGuardDecision
    data class Blocked(val reason: GuardBlockReason, val rawInput: String) : PhoneGuardDecision
}

/**
 * Bộ bảo vệ an toàn số điện thoại và TEST MODE.
 *
 * Quy tắc bắt buộc:
 * 1. Luôn chặn tuyệt đối các số khẩn cấp thật (113, 114, 115, 112, 911, 999, 000...)
 *    trong mọi luồng gửi SMS tự động, kể cả khi tắt TEST MODE.
 * 2. Khi [isTestMode] = true: chặn mọi cuộc gọi/SMS thật (trừ khi truyền rõ [testAllowlist]
 *    cho mục đích kiểm thử nội bộ với số thử nghiệm).
 * 3. Chuẩn hóa số Việt Nam về dạng E.164 (`09xxxxxxxx` → `+849xxxxxxxx`) để khớp với backend Ktor.
 */
object EmergencyNumberGuard {

    private val EMERGENCY_NUMBERS = setOf(
        "111", "112", "113", "114", "115",
        "911", "999", "000", "110", "119",
    )

    /**
     * Loại bỏ khoảng trắng, gạch nối, dấu ngoặc và mã quay số ẩn (`#31#`, `*31#`) để kiểm tra chính xác.
     */
    fun stripDialFormatting(rawPhone: String): String {
        var cleaned = rawPhone.trim()
            .replace(Regex("[\\s\\-().]"), "")
        if (cleaned.startsWith("#31#") || cleaned.startsWith("*31#")) {
            cleaned = cleaned.drop(4)
        }
        return cleaned
    }

    /**
     * Kiểm tra một chuỗi có phải số khẩn cấp thật hay không (kể cả khi gắn tiền tố +84/84/0).
     */
    fun isEmergencyNumber(rawPhone: String): Boolean {
        val cleaned = stripDialFormatting(rawPhone)
        if (cleaned.isEmpty()) return false
        val digitsOnly = cleaned.removePrefix("+")
        if (digitsOnly in EMERGENCY_NUMBERS) return true
        // Kiểm tra biến thể có mã vùng Việt Nam như +84113, 84115, 0113
        val withoutVnPrefix = when {
            digitsOnly.startsWith("84") -> digitsOnly.removePrefix("84")
            digitsOnly.startsWith("0") -> digitsOnly.removePrefix("0")
            else -> digitsOnly
        }
        return withoutVnPrefix in EMERGENCY_NUMBERS
    }

    /**
     * Chuẩn hóa số điện thoại về dạng E.164 cho Việt Nam (`+84...`).
     * Ví dụ: `0901 234 123` → `+84901234123`, `84901234123` → `+84901234123`.
     */
    fun normalizePhoneE164(rawPhone: String): String {
        val cleaned = stripDialFormatting(rawPhone)
        if (cleaned.isEmpty()) return ""
        return when {
            cleaned.startsWith("+") -> cleaned
            cleaned.startsWith("00") && cleaned.length > 4 -> "+${cleaned.drop(2)}"
            cleaned.startsWith("84") && cleaned.length in 10..12 -> "+$cleaned"
            cleaned.startsWith("0") && cleaned.length in 9..11 -> "+84${cleaned.drop(1)}"
            else -> cleaned
        }
    }

    /**
     * Kiểm tra trước khi gửi SMS (tự động hoặc qua Intent).
     * - Số khẩn cấp thật: LUÔN bị chặn ở mọi chế độ.
     * - TEST MODE: chặn mặc định; chỉ cho phép nếu [allowTestAllowlist] = true và số nằm trong [testAllowlist].
     */
    fun evaluateSmsTarget(
        rawPhone: String,
        isTestMode: Boolean,
        testAllowlist: Set<String> = emptySet(),
        allowTestAllowlist: Boolean = false,
    ): PhoneGuardDecision {
        if (isEmergencyNumber(rawPhone)) {
            return PhoneGuardDecision.Blocked(GuardBlockReason.EMERGENCY_NUMBER_FORBIDDEN, rawPhone)
        }
        val normalized = normalizePhoneE164(rawPhone)
        val digits = normalized.removePrefix("+")
        if (digits.length < 7 || !digits.all { it.isDigit() }) {
            return PhoneGuardDecision.Blocked(GuardBlockReason.INVALID_PHONE_NUMBER, rawPhone)
        }
        if (isTestMode) {
            val normalizedAllowlist = testAllowlist.map { normalizePhoneE164(it) }.toSet()
            if (allowTestAllowlist && normalized in normalizedAllowlist) {
                return PhoneGuardDecision.Allowed(normalized)
            }
            return PhoneGuardDecision.Blocked(GuardBlockReason.TEST_MODE_BLOCKED, rawPhone)
        }
        return PhoneGuardDecision.Allowed(normalized)
    }

    /**
     * Kiểm tra trước khi mở trình quay số (`ACTION_DIAL`).
     * - Trong TEST MODE: chặn gọi tới 113/114/115 và mọi số thật ngoài [testAllowlist].
     * - Ngoài TEST MODE: cho phép quay số (kể cả 113/114/115 khi người dùng chủ động bấm nút gọi).
     */
    fun evaluateDialTarget(
        rawPhone: String,
        isTestMode: Boolean,
        testAllowlist: Set<String> = emptySet(),
    ): PhoneGuardDecision {
        val cleaned = stripDialFormatting(rawPhone)
        if (cleaned.isEmpty()) {
            return PhoneGuardDecision.Blocked(GuardBlockReason.INVALID_PHONE_NUMBER, rawPhone)
        }
        if (isEmergencyNumber(cleaned)) {
            return if (isTestMode) {
                PhoneGuardDecision.Blocked(GuardBlockReason.EMERGENCY_NUMBER_FORBIDDEN, rawPhone)
            } else {
                PhoneGuardDecision.Allowed(cleaned)
            }
        }
        val normalized = normalizePhoneE164(cleaned)
        if (isTestMode) {
            val normalizedAllowlist = testAllowlist.map { normalizePhoneE164(it) }.toSet()
            if (normalized !in normalizedAllowlist) {
                return PhoneGuardDecision.Blocked(GuardBlockReason.TEST_MODE_BLOCKED, rawPhone)
            }
        }
        return PhoneGuardDecision.Allowed(normalized)
    }
}
