package com.example.sossafe.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ServerContactDto(
    val id: Long,

    @SerialName("user_id")
    val userId: Long,

    @SerialName("full_name")
    val fullName: String,

    val phone: String,

    val email: String? = null,

    val relationship: String? = null,

    val priority: Int = 1,

    @SerialName("linked_user_id")
    val linkedUserId: Long? = null
)

@Serializable
data class SaveContactRequestDto(
    val fullName: String,
    val phone: String,
    val email: String? = null,
    val relationship: String? = null,
    val priority: Int = 1
)

@Serializable
data class LinkContactRequestDto(
    val email: String
)

@Serializable
data class CreateContactResponseDto(
    val success: Boolean,
    val id: Long
)

