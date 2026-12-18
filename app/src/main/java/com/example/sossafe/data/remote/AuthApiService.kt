
package com.example.sossafe.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT

interface AuthApiService {

    @POST("api/auth/forgot-password")
    suspend fun forgotPassword(
        @Body body: ForgotPasswordRequestDto
    ): Response<Unit>

    @POST("api/auth/reset-password")
    suspend fun resetPassword(
        @Body body: ResetPasswordRequestDto
    ): Response<Unit>

    @GET("api/auth/verify")
    suspend fun verifyToken(
        @Header("Authorization") authorization: String
    ): Response<Unit>

    @PUT("api/users/profile")
    suspend fun updateProfile(
        @Header("Authorization") authorization: String,
        @Body body: UpdateProfileRequestDto
    ): Response<Unit>

    @POST("api/auth/logout")
    suspend fun logout(
        @Header("Authorization") authorization: String
    ): Response<Unit>

    @POST("api/auth/register")
    suspend fun register(
        @Body body: RegisterRequestDto
    ): Response<RegisterResponseDto>

    @POST("api/auth/login")
    suspend fun login(
        @Body body: LoginRequestDto
    ): Response<LoginResponseDto>

    @GET("api/users/profile")
    suspend fun getProfile(
        @Header("Authorization") authorization: String
    ): Response<UserProfileDto>

    @POST("auth/refresh")
    suspend fun refreshToken(
        @Body body: RefreshTokenRequestDto
    ): Response<RefreshTokenResponseDto>
}

