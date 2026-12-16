package com.example.sossafe.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class RefreshTokenRequestDto(
    val refreshToken: String,
)

@Serializable
data class RefreshTokenResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long? = null,
    val userId: String? = null,
)

@Serializable
data class SosLocationDto(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val address: String? = null,
    val batteryPercent: Int? = null,
    val recordedAt: String,
)

@Serializable
data class CreateSosRequestDto(
    val emergencyType: String,
    val message: String,
    val recipientContactIds: List<String>,
    val recipientPhones: List<String> = emptyList(),
    val location: SosLocationDto? = null,
    val locationConsentAt: String? = null,
    val isTestMode: Boolean = false,
    val clientCreatedAt: String,
)

@Serializable
data class SosRecipientDto(
    val recipientId: String,
    val contactId: String = "",
    val name: String,
    val phoneE164: String,
    val hasAccount: Boolean = false,
    val canAck: Boolean = false,
    val deliveryStatus: String = "QUEUED",
    val deliveryChannel: String? = null,
    val sentAt: String? = null,
    val deliveredAt: String? = null,
    val acknowledgedAt: String? = null,
)

@Serializable
data class CreateSosResponseDto(
    val id: String,
    val status: String,
    val emergencyType: String,
    val message: String = "",
    val otpCode: String? = null,
    val isTestMode: Boolean = false,
    val createdAt: String,
    val locationConsentAt: String? = null,
    val recipients: List<SosRecipientDto> = emptyList(),
)

@Serializable
data class EndSosRequestDto(
    val reason: String,
    val endedAt: String,
)

@Serializable
data class EndSosResponseDto(
    val id: String,
    val status: String,
    val endedAt: String,
)

@Serializable
data class LocationSampleDto(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null,
    val batteryPercent: Int? = null,
    val recordedAt: String,
)

@Serializable
data class UploadLocationsRequestDto(
    val samples: List<LocationSampleDto>,
)

@Serializable
data class UploadLocationsResponseDto(
    val acceptedCount: Int,
    val latestRecordedAt: String? = null,
)

@Serializable
data class SosEventDetailResponseDto(
    val id: String,
    val status: String,
    val emergencyType: String,
    val message: String = "",
    val otpCode: String? = null,
    val isTestMode: Boolean = false,
    val createdAt: String,
    val endedAt: String? = null,
    val latestLocation: SosLocationDto? = null,
    val recipients: List<SosRecipientDto> = emptyList(),
)

@Serializable
data class SosHistoryItemDto(
    val id: String,
    val emergencyType: String,
    val status: String,
    val message: String = "",
    val address: String = "",
    val createdAt: String,
    val endedAt: String? = null,
    val acknowledgedCount: Int = 0,
    val deliveredCount: Int = 0,
    val totalRecipients: Int = 0,
    val sentByMe: Boolean = true,
)

@Serializable
data class SosHistoryPageDto(
    val items: List<SosHistoryItemDto> = emptyList(),
    val page: Int = 1,
    val pageSize: Int = 20,
    val totalItems: Int = 0,
    val hasMore: Boolean = false,
)

@Serializable
data class ContactDto(
    val id: String,
    val name: String,
    val phone: String,
    val priority: Int = 1,
    val email: String = "",
    val relation: String = "",
    val hasAccount: Boolean = false,
)

@Serializable
data class ContactsResponseDto(
    val items: List<ContactDto> = emptyList(),
)

@Serializable
data class UpsertContactRequestDto(
    val name: String,
    val phone: String,
    val priority: Int,
    val email: String = "",
    val relation: String = "",
)

@Serializable
data class UpdateFcmTokenRequestDto(
    val deviceId: String,
    val fcmToken: String,
    val platform: String = "ANDROID",
    val appVersion: String = "1.0",
)

@Serializable
data class ReportDeliveryRequestDto(
    val status: String,
    val channel: String,
    val reportedAt: String,
    val errorCode: String? = null,
)

@Serializable
data class ReportDeliveryResponseDto(
    val recipientId: String,
    val deliveryStatus: String,
    val updatedAt: String,
)

@Serializable
data class AckSosRequestDto(
    val note: String? = null,
    val acknowledgedAt: String,
)

@Serializable
data class AckSosResponseDto(
    val sosEventId: String,
    val recipientId: String,
    val deliveryStatus: String,
    val acknowledgedAt: String,
)

@Serializable
data class SenderInfoDto(
    val userId: String,
    val displayName: String,
    val phoneE164: String,
)

@Serializable
data class RecipientViewResponseDto(
    val id: String,
    val status: String,
    val emergencyType: String,
    val message: String = "",
    val createdAt: String,
    val endedAt: String? = null,
    val sender: SenderInfoDto,
    val latestLocation: SosLocationDto? = null,
    val myRecipientId: String = "",
    val myDeliveryStatus: String = "SENT",
    val myAcknowledgedAt: String? = null,
)

@Serializable
data class ApiErrorEnvelopeDto(
    val error: ApiErrorBodyDto? = null,
)

@Serializable
data class ApiErrorBodyDto(
    val code: String = "UNKNOWN",
    val message: String = "Đã xảy ra lỗi không xác định",
    val requestId: String? = null,
)
