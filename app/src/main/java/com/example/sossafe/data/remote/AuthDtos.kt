
package com.example.sossafe.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequestDto(
    val fullName: String,
    val email: String,
    val password: String
)

@Serializable
data class RegisterResponseDto(
    val success: Boolean,
    val message: String
)

@Serializable
data class LoginRequestDto(
    val email: String,
    val password: String
)

@Serializable
data class LoginResponseDto(
    val success: Boolean,
    val message: String,
    val token: String? = null
)

@Serializable
data class UserProfileDto(
    val id: Long,

    @SerialName("full_name")
    val fullName: String,

    val email: String,
    val phone: String? = null,

    @SerialName("avatar_url")
    val avatarUrl: String? = null,

    @SerialName("location_sharing")
    val locationSharing: Boolean = false
)

@Serializable
data class UpdateProfileRequestDto(
    val fullName: String,
    val phone: String
)

@Serializable
data class ForgotPasswordRequestDto(
    val email: String
)

@Serializable
data class ResetPasswordRequestDto(
    val token: String,
    val password: String
)
