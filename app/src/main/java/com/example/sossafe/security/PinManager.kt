package com.example.sossafe.security

import android.content.Context
import com.example.sossafe.core.contract.PinVerifyResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64
import kotlin.math.ceil

@Serializable
data class StoredPinBundle(
    val safePin: HashedPinRecord,
    val duressPin: HashedPinRecord? = null,
    val updatedAtEpochMs: Long,
)

/**
 * Trạng thái cấu hình PIN công khai cho UI (tuyệt đối không lộ PIN hay mã băm).
 */
data class PinConfigState(
    val hasSafePin: Boolean = false,
    val hasDuressPin: Boolean = false,
    val failedAttempts: Int = 0,
    val lockoutUntilEpochMs: Long = 0L,
) {
    val statusSummary: String
        get() = when {
            hasSafePin && hasDuressPin -> "Đã cài đặt cả hai"
            hasSafePin -> "Đã cài PIN an toàn"
            else -> "Chưa cài đặt PIN"
        }
}

sealed interface PinSaveOutcome {
    data object Saved : PinSaveOutcome
    data class ValidationError(val message: String) : PinSaveOutcome
    data class StorageError(val message: String) : PinSaveOutcome
}

/**
 * Nơi lưu trữ blob mã hóa của bản ghi PIN (tách interface để unit test không cần SharedPreferences).
 */
interface EncryptedBlobStore {
    fun readBase64(): String?
    fun writeBase64(value: String)
    fun clear()
}

class SharedPrefsEncryptedBlobStore(
    context: Context,
    prefsName: String = "sossafe_secure_pin_store",
    private val key: String = "pin_bundle_v1",
) : EncryptedBlobStore {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun readBase64(): String? = prefs.getString(key, null)

    override fun writeBase64(value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun clear() {
        prefs.edit().remove(key).apply()
    }
}

class InMemoryEncryptedBlobStore : EncryptedBlobStore {
    @Volatile
    private var stored: String? = null
    override fun readBase64(): String? = stored
    override fun writeBase64(value: String) {
        stored = value
    }

    override fun clear() {
        stored = null
    }
}

/**
 * Quản lý thiết lập và xác thực PIN an toàn & PIN ép buộc (SD08, SD12, SD15).
 *
 * Bảo mật:
 * - Băm PIN bằng PBKDF2-HMAC-SHA256 kèm salt ngẫu nhiên 16 byte qua [PinCryptoEngine].
 * - Toàn bộ gói băm được mã hóa thêm bằng khóa AES-256-GCM trong Android Keystore ([CryptoBox]).
 * - Không bao giờ lưu PIN thô, không log PIN, và không gửi PIN lên máy chủ.
 * - Giới hạn số lần nhập sai liên tiếp ([MAX_FAILED_ATTEMPTS]) kèm thời gian khóa tạm ([LOCKOUT_DURATION_MS]).
 */
class PinManager(
    private val blobStore: EncryptedBlobStore,
    private val cryptoBox: CryptoBox,
    private val cryptoEngine: PinCryptoEngine = PinCryptoEngine(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {

    private val mutex = Mutex()
    private var failedAttempts: Int = 0
    private var lockoutUntilEpochMs: Long = 0L

    private val _state = MutableStateFlow(loadInitialConfigState())
    val state: StateFlow<PinConfigState> = _state.asStateFlow()

    suspend fun savePins(
        safePin: String,
        confirmSafePin: String,
        duressPin: String?,
        confirmDuressPin: String?,
    ): PinSaveOutcome {
        val validation = cryptoEngine.validateSetupInputs(
            safePin = safePin,
            confirmSafePin = confirmSafePin,
            duressPin = duressPin,
            confirmDuressPin = confirmDuressPin,
        )
        if (validation is PinValidationResult.Error) {
            return PinSaveOutcome.ValidationError(validation.message)
        }

        return mutex.withLock {
            withContext(computeDispatcher) {
                runCatching {
                    val safeRecord = cryptoEngine.hashPin(safePin)
                    val duressRecord = duressPin?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        cryptoEngine.hashPin(it)
                    }
                    val bundle = StoredPinBundle(
                        safePin = safeRecord,
                        duressPin = duressRecord,
                        updatedAtEpochMs = clockMs(),
                    )
                    val serialized = json.encodeToString(bundle).toByteArray(Charsets.UTF_8)
                    val encrypted = cryptoBox.encrypt(serialized)
                    blobStore.writeBase64(Base64.getEncoder().encodeToString(encrypted))
                    failedAttempts = 0
                    lockoutUntilEpochMs = 0L
                    _state.value = PinConfigState(
                        hasSafePin = true,
                        hasDuressPin = duressRecord != null,
                        failedAttempts = 0,
                        lockoutUntilEpochMs = 0L,
                    )
                    PinSaveOutcome.Saved
                }.getOrElse { error ->
                    PinSaveOutcome.StorageError(
                        "Không thể lưu PIN an toàn vào Keystore: ${error.localizedMessage ?: "lỗi không xác định"}",
                    )
                }
            }
        }
    }

    suspend fun verifyPin(candidatePin: String): PinVerifyResult = mutex.withLock {
        val now = clockMs()
        if (lockoutUntilEpochMs > now) {
            val remainingSec = ceil((lockoutUntilEpochMs - now) / 1000.0).toInt().coerceAtLeast(1)
            return@withLock PinVerifyResult.LockedOut(remainingSec)
        }

        withContext(computeDispatcher) {
            val bundle = readBundleLocked() ?: return@withContext PinVerifyResult.NotConfigured

            if (cryptoEngine.verifyPin(candidatePin, bundle.safePin)) {
                failedAttempts = 0
                lockoutUntilEpochMs = 0L
                publishState(bundle)
                return@withContext PinVerifyResult.Verified
            }

            val duressRecord = bundle.duressPin
            if (duressRecord != null && cryptoEngine.verifyPin(candidatePin, duressRecord)) {
                failedAttempts = 0
                lockoutUntilEpochMs = 0L
                publishState(bundle)
                return@withContext PinVerifyResult.Duress
            }

            failedAttempts += 1
            if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
                lockoutUntilEpochMs = clockMs() + LOCKOUT_DURATION_MS
                failedAttempts = 0
                publishState(bundle)
                val remainingSec = (LOCKOUT_DURATION_MS / 1000L).toInt()
                return@withContext PinVerifyResult.LockedOut(remainingSec)
            }

            publishState(bundle)
            PinVerifyResult.Invalid
        }
    }

    suspend fun clearPins() = mutex.withLock {
        blobStore.clear()
        failedAttempts = 0
        lockoutUntilEpochMs = 0L
        _state.value = PinConfigState()
    }

    private fun loadInitialConfigState(): PinConfigState {
        val bundle = readBundleLocked()
        return PinConfigState(
            hasSafePin = bundle != null,
            hasDuressPin = bundle?.duressPin != null,
            failedAttempts = failedAttempts,
            lockoutUntilEpochMs = lockoutUntilEpochMs,
        )
    }

    private fun readBundleLocked(): StoredPinBundle? {
        val encoded = blobStore.readBase64() ?: return null
        return runCatching {
            val encrypted = Base64.getDecoder().decode(encoded)
            val plaintext = cryptoBox.decrypt(encrypted)
            json.decodeFromString<StoredPinBundle>(plaintext.toString(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun publishState(bundle: StoredPinBundle) {
        _state.value = PinConfigState(
            hasSafePin = true,
            hasDuressPin = bundle.duressPin != null,
            failedAttempts = failedAttempts,
            lockoutUntilEpochMs = lockoutUntilEpochMs,
        )
    }

    companion object {
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 30_000L
    }
}
