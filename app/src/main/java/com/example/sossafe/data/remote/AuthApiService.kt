package com.example.sossafe.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Retrofit service tách riêng cho `POST /auth/refresh` (dùng OkHttpClient không gắn
 * [TokenRefreshAuthenticator] để tránh vòng lặp vô hạn khi chính refresh trả 401).
 */
interface AuthApiService {
    @POST("auth/refresh")
    suspend fun refreshToken(
        @Body body: RefreshTokenRequestDto,
    ): Response<RefreshTokenResponseDto>
}
