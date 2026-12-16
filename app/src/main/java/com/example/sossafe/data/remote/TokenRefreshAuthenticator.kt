package com.example.sossafe.data.remote

import com.example.sossafe.core.contract.AuthTokenProvider
import com.example.sossafe.core.contract.AuthTokens
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * Xử lý HTTP 401 tự động: gọi `POST /auth/refresh` tối đa 1 lần cho mỗi chuỗi request,
 * đồng bộ khóa (synchronized) để nhiều request cùng nhận 401 không bắn refresh trùng.
 * Nếu refresh thất bại thì xóa token để UI điều hướng người dùng đăng nhập lại.
 */
class TokenRefreshAuthenticator(
    private val authTokenProvider: AuthTokenProvider,
    private val authApiService: AuthApiService,
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= MAX_AUTH_RETRY) {
            return null
        }

        val failedToken = response.request.header("Authorization")
            ?.removePrefix("Bearer ")
            ?.trim()

        synchronized(this) {
            return runBlocking {
                val currentToken = authTokenProvider.getAccessToken()
                if (!currentToken.isNullOrBlank() && currentToken != failedToken) {
                    return@runBlocking response.request.newBuilder()
                        .header("Authorization", "Bearer $currentToken")
                        .build()
                }

                val refreshToken = authTokenProvider.getRefreshToken()
                if (refreshToken.isNullOrBlank()) {
                    authTokenProvider.clearTokens()
                    return@runBlocking null
                }

                val refreshResult = runCatching {
                    authApiService.refreshToken(RefreshTokenRequestDto(refreshToken))
                }.getOrNull()

                val body = refreshResult?.takeIf { it.isSuccessful }?.body()
                if (body == null || body.accessToken.isBlank()) {
                    authTokenProvider.clearTokens()
                    return@runBlocking null
                }

                val expiresAt = body.expiresInSeconds?.let {
                    System.currentTimeMillis() + it * 1000L
                }
                authTokenProvider.saveTokens(
                    AuthTokens(
                        accessToken = body.accessToken,
                        refreshToken = body.refreshToken,
                        userId = body.userId ?: authTokenProvider.getCurrentUserId(),
                        expiresAtEpochMs = expiresAt,
                    ),
                )

                response.request.newBuilder()
                    .header("Authorization", "Bearer ${body.accessToken}")
                    .build()
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    companion object {
        private const val MAX_AUTH_RETRY = 2
    }
}
