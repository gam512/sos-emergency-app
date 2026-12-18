package com.example.sossafe.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Giao diện mã hóa/giải mã đối xứng AES-256-GCM.
 * Định dạng đầu ra: `[1 byte độ dài IV][IV (12 bytes)][ciphertext + 16-byte GCM auth tag]`.
 *
 * Thiết kế trừu tượng để production dùng [AndroidKeystoreCryptoBox] (khóa không bao giờ rời khỏi
 * Android Keystore) còn unit test JVM dùng [InMemoryAesGcmCryptoBox].
 */
interface CryptoBox {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(payload: ByteArray): ByteArray
}

/**
 * Mã hóa cục bộ bằng khóa AES-256-GCM lưu trong `AndroidKeyStore`.
 * Dùng chung để bảo vệ kho băm PIN và tệp ghi âm bằng chứng (SD15, SD20).
 */
class AndroidKeystoreCryptoBox(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : CryptoBox {

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return packPayload(iv, ciphertext)
    }

    override fun decrypt(payload: ByteArray): ByteArray {
        val (iv, ciphertext) = unpackPayload(payload)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        const val DEFAULT_KEY_ALIAS = "sossafe_master_aes_gcm_v1"
        const val AUDIO_KEY_ALIAS = "sossafe_audio_evidence_aes_gcm_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        internal fun packPayload(iv: ByteArray, ciphertext: ByteArray): ByteArray {
            require(iv.size in 1..127) { "Invalid IV length: ${iv.size}" }
            val result = ByteArray(1 + iv.size + ciphertext.size)
            result[0] = iv.size.toByte()
            System.arraycopy(iv, 0, result, 1, iv.size)
            System.arraycopy(ciphertext, 0, result, 1 + iv.size, ciphertext.size)
            return result
        }

        internal fun unpackPayload(payload: ByteArray): Pair<ByteArray, ByteArray> {
            require(payload.size >= 2) { "Encrypted payload too short" }
            val ivLen = payload[0].toInt() and 0xFF
            require(ivLen in 12..16 && payload.size > 1 + ivLen) { "Corrupted IV header" }
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
            return iv to ciphertext
        }
    }
}

/**
 * Bản cài đặt AES-256-GCM thuần JVM phục vụ unit test (không phụ thuộc AndroidKeyStore).
 */
class InMemoryAesGcmCryptoBox(
    keyBytes: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) },
) : CryptoBox {

    private val secretKey: SecretKey = SecretKeySpec(keyBytes.copyOf(32), "AES")
    private val secureRandom = SecureRandom()

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return AndroidKeystoreCryptoBox.packPayload(iv, ciphertext)
    }

    override fun decrypt(payload: ByteArray): ByteArray {
        val (iv, ciphertext) = AndroidKeystoreCryptoBox.unpackPayload(payload)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }
}
