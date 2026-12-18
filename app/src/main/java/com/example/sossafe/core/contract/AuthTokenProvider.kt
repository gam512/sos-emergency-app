package com.example.sossafe.core.contract

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Cặp token xác thực trả về từ backend Ktor (`POST /auth/login` hoặc `POST /auth/refresh`).
 */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
    val expiresAtEpochMs: Long? = null,
)

/**
 * Hợp đồng đọc/ghi JWT token cho tầng mạng và luồng điều hướng.
 *
 * - **Người triển khai chính**: Hồng Gấm / Vũ Bảo (DataStore mã hóa bằng Android Keystore / Tink).
 * - **Người tiêu dùng**: Thanh Hải (`AuthInterceptor`, `TokenRefreshAuthenticator`, `ReceiverScreen` kiểm tra đăng nhập).
 *
 * ### Hợp đồng hành vi bắt buộc
 * 1. **Thread-safety**: An toàn khi `OkHttp Authenticator` và UI đọc/ghi đồng thời.
 * 2. **Atomic update**: [saveTokens] phải cập nhật đồng bộ cả accessToken và refreshToken.
 * 3. **Logout / Refresh thất bại**: Gọi [clearTokens] phải xóa sạch token để [isLoggedIn] phát `false`.
 * 4. **Bảo mật**: Không ghi log giá trị token ở bất kỳ bản build nào.
 */
interface AuthTokenProvider {
    suspend fun getAccessToken(): String?
    suspend fun getRefreshToken(): String?
    suspend fun getCurrentUserId(): String?
    suspend fun saveTokens(tokens: AuthTokens)
    suspend fun clearTokens()
    fun isLoggedIn(): Flow<Boolean>
}

/**
 * Bản cài đặt in-memory tạm thời cho phát triển & unit test (KHÔNG dùng cho bản phát hành).
 */
class InMemoryAuthTokenProvider(
    initialTokens: AuthTokens? = null,
) : AuthTokenProvider {
    private val mutex = Mutex()
    private val state = MutableStateFlow(initialTokens)

    override suspend fun getAccessToken(): String? = mutex.withLock { state.value?.accessToken }

    override suspend fun getRefreshToken(): String? = mutex.withLock { state.value?.refreshToken }

    override suspend fun getCurrentUserId(): String? = mutex.withLock { state.value?.userId }

    override suspend fun saveTokens(tokens: AuthTokens) = mutex.withLock {
        state.value = tokens
    }

    override suspend fun clearTokens() = mutex.withLock {
        state.value = null
    }

    override fun isLoggedIn(): Flow<Boolean> = state.map { !it?.accessToken.isNullOrBlank() }
}
