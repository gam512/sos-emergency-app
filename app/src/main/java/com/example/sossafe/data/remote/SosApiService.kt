package com.example.sossafe.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Giao diện Retrofit bám sát tài liệu `docs/API_CONTRACT_SOS.md`.
 */
interface SosApiService {

    @POST("sos")
    suspend fun createSos(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: CreateSosRequestDto,
    ): Response<CreateSosResponseDto>

    @POST("sos/{id}/end")
    suspend fun endSos(
        @Path("id") eventId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: EndSosRequestDto,
    ): Response<EndSosResponseDto>

    @POST("sos/{id}/locations")
    suspend fun uploadLocations(
        @Path("id") eventId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: UploadLocationsRequestDto,
    ): Response<UploadLocationsResponseDto>

    @GET("sos/{id}")
    suspend fun getSosDetail(
        @Path("id") eventId: String,
    ): Response<SosEventDetailResponseDto>

    @GET("sos")
    suspend fun getSosHistory(
        @Query("filter") filter: String = "ALL",
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20,
    ): Response<SosHistoryPageDto>

    @GET("contacts")
    suspend fun getContacts(): Response<ContactsResponseDto>

    @POST("contacts")
    suspend fun createContact(
        @Body body: UpsertContactRequestDto,
    ): Response<ContactDto>

    @PUT("contacts/{id}")
    suspend fun updateContact(
        @Path("id") contactId: String,
        @Body body: UpsertContactRequestDto,
    ): Response<ContactDto>

    @DELETE("contacts/{id}")
    suspend fun deleteContact(
        @Path("id") contactId: String,
    ): Response<Unit>

    @PUT("devices/fcm-token")
    suspend fun updateFcmToken(
        @Body body: UpdateFcmTokenRequestDto,
    ): Response<Unit>

    @POST("sos/{id}/recipients/{rid}/delivery")
    suspend fun reportDelivery(
        @Path("id") eventId: String,
        @Path("rid") recipientId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: ReportDeliveryRequestDto,
    ): Response<ReportDeliveryResponseDto>

    @POST("sos/{id}/ack")
    suspend fun acknowledgeSos(
        @Path("id") eventId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: AckSosRequestDto,
    ): Response<AckSosResponseDto>

    @GET("sos/{id}/recipient-view")
    suspend fun getRecipientView(
        @Path("id") eventId: String,
    ): Response<RecipientViewResponseDto>
}
