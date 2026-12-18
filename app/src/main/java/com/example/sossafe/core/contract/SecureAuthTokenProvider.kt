package com.example.sossafe.core.contract

import android.content.Context
import android.util.Base64
import com.example.sossafe.security.AndroidKeystoreCryptoBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class StoredAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
    val expiresAtEpochMs: Long? = null
)

class SecureAuthTokenProvider(
    context: Context
) : AuthTokenProvider {

    private val prefs = context.applicationContext
        .getSharedPreferences(
            "sossafe_secure_auth_store",
            Context.MODE_PRIVATE
        )

    private val cryptoBox = AndroidKeystoreCryptoBox(
        "sossafe_auth_aes_gcm_v1"
    )

    private val json = Json {
        ignoreUnknownKeys = true
    }

    private val mutex = Mutex()

    private val state = MutableStateFlow<AuthTokens?>(null)

    private var initialized = false

    private suspend fun loadIfNeeded() {
        if (!initialized) {
            state.value = withContext(Dispatchers.IO) {
                loadTokens()
            }
            initialized = true
        }
    }

    private fun loadTokens(): AuthTokens? {
        return try {
            val encoded = prefs.getString(
                "auth_bundle_v1", null
            ) ?: return null

            val encrypted = Base64.decode(
                encoded, Base64.NO_WRAP
            )

            val decrypted = cryptoBox.decrypt(encrypted)

            val stored = json.decodeFromString<StoredAuthTokens>(
                decrypted.toString(Charsets.UTF_8)
            )

            AuthTokens(
                accessToken = stored.accessToken,
                refreshToken = stored.refreshToken,
                userId = stored.userId,
                expiresAtEpochMs = stored.expiresAtEpochMs
            )
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun getAccessToken(): String? =
        mutex.withLock {
            loadIfNeeded()
            state.value?.accessToken
        }

    override suspend fun getRefreshToken(): String? =
        mutex.withLock {
            loadIfNeeded()
            state.value?.refreshToken
        }

    override suspend fun getCurrentUserId(): String? =
        mutex.withLock {
            loadIfNeeded()
            state.value?.userId
        }

    override suspend fun saveTokens(
        tokens: AuthTokens
    ) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val stored = StoredAuthTokens(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken,
                    userId = tokens.userId,
                    expiresAtEpochMs = tokens.expiresAtEpochMs
                )

                val plaintext = json.encodeToString(
                    StoredAuthTokens.serializer(),
                    stored
                ).toByteArray(Charsets.UTF_8)

                val encrypted = cryptoBox.encrypt(plaintext)

                val encoded = Base64.encodeToString(
                    encrypted,
                    Base64.NO_WRAP
                )

                check(
                    prefs.edit()
                        .putString("auth_bundle_v1", encoded)
                        .commit()
                ) {
                    "Không thể lưu phiên đăng nhập"
                }
            }

            initialized = true
            state.value = tokens
        }
    }

    override suspend fun clearTokens() {
        mutex.withLock {
            initialized = true
            state.value = null

            withContext(Dispatchers.IO) {
                check(
                    prefs.edit()
                        .remove("auth_bundle_v1")
                        .commit()
                ) {
                    "Không thể xóa phiên đăng nhập"
                }
            }
        }
    }

    suspend fun clearTokensIfCurrent(
        failedToken: String
    ): Boolean = mutex.withLock {
        loadIfNeeded()

        if (state.value?.accessToken != failedToken) {
            return@withLock false
        }

        withContext(Dispatchers.IO) {
            check(
                prefs.edit()
                    .remove("auth_bundle_v1")
                    .commit()
            ) {
                "Không thể xóa phiên đăng nhập"
            }
        }

        state.value = null
        initialized = true
        true
    }

    override fun isLoggedIn(): Flow<Boolean> =
        state.map {
            !it?.accessToken.isNullOrBlank()
        }
}

