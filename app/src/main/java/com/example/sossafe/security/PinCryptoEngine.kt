package com.example.sossafe.security

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Bản ghi băm PIN đã qua KDF (PBKDF2-HMAC-SHA256) kèm salt ngẫu nhiên 16 byte.
 * Không bao giờ chứa chuỗi PIN thô.
 */
@Serializable
data class HashedPinRecord(
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int,
)

/**
 * Kết quả kiểm tra tính hợp lệ khi thiết lập PIN an toàn và PIN ép buộc (SD15).
 */
sealed interface PinValidationResult {
    data object Valid : PinValidationResult
    data class Error(val message: String) : PinValidationResult
}

/**
 * Bộ băm và xác thực PIN dùng PBKDF2-HMAC-SHA256 + so sánh thời gian hằng (chống timing attack).
 * Hoàn toàn thuần JVM để unit test chạy trực tiếp không cần thiết bị Android.
 */
class PinCryptoEngine(
    private val iterations: Int = DEFAULT_ITERATIONS,
    private val secureRandom: SecureRandom = SecureRandom(),
) {

    fun validatePinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }

    fun validateSetupInputs(
        safePin: String,
        confirmSafePin: String,
        duressPin: String?,
        confirmDuressPin: String?,
    ): PinValidationResult {
        if (!validatePinFormat(safePin)) {
            return PinValidationResult.Error("PIN an toàn phải gồm từ $MIN_PIN_LENGTH đến $MAX_PIN_LENGTH chữ số.")
        }
        if (safePin != confirmSafePin) {
            return PinValidationResult.Error("Xác nhận PIN an toàn không khớp.")
        }
        val cleanDuress = duressPin?.trim().orEmpty()
        val cleanConfirmDuress = confirmDuressPin?.trim().orEmpty()
        if (cleanDuress.isNotEmpty() || cleanConfirmDuress.isNotEmpty()) {
            if (!validatePinFormat(cleanDuress)) {
                return PinValidationResult.Error("PIN ép buộc phải gồm từ $MIN_PIN_LENGTH đến $MAX_PIN_LENGTH chữ số.")
            }
            if (cleanDuress != cleanConfirmDuress) {
                return PinValidationResult.Error("Xác nhận PIN ép buộc không khớp.")
            }
            if (cleanDuress == safePin) {
                return PinValidationResult.Error("PIN ép buộc phải khác PIN an toàn để tránh nhầm lẫn.")
            }
        }
        return PinValidationResult.Valid
    }

    fun hashPin(pin: String): HashedPinRecord {
        require(validatePinFormat(pin)) { "Invalid PIN format" }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val derived = deriveKey(pin, salt, iterations)
        return HashedPinRecord(
            saltBase64 = Base64.getEncoder().encodeToString(salt),
            hashBase64 = Base64.getEncoder().encodeToString(derived),
            iterations = iterations,
        )
    }

    fun verifyPin(candidatePin: String, record: HashedPinRecord): Boolean {
        if (!validatePinFormat(candidatePin)) return false
        val salt = runCatching { Base64.getDecoder().decode(record.saltBase64) }.getOrNull() ?: return false
        val expected = runCatching { Base64.getDecoder().decode(record.hashBase64) }.getOrNull() ?: return false
        val actual = deriveKey(candidatePin, salt, record.iterations)
        return try {
            MessageDigest.isEqual(actual, expected)
        } finally {
            actual.fill(0)
            expected.fill(0)
        }
    }

    private fun deriveKey(pin: String, salt: ByteArray, iterCount: Int): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterCount, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    companion object {
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 6
        const val DEFAULT_ITERATIONS = 100_000
        private const val SALT_BYTES = 16
        private const val KEY_LENGTH_BITS = 256
        private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    }
}
