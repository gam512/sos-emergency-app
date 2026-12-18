package com.example.sossafe.data.remote

import retrofit2.Response
import retrofit2.http.*

interface ContactApiService {

    @GET("api/contacts")
    suspend fun getContacts(
        @Header("Authorization") authorization: String
    ): Response<List<ServerContactDto>>

    @POST("api/contacts")
    suspend fun createContact(
        @Header("Authorization") authorization: String,
        @Body body: SaveContactRequestDto
    ): Response<CreateContactResponseDto>

    @PUT("api/contacts/{id}")
    suspend fun updateContact(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: SaveContactRequestDto
    ): Response<Unit>

    @DELETE("api/contacts/{id}")
    suspend fun deleteContact(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): Response<Unit>

    @PUT("api/contacts/{id}/link")
    suspend fun linkContact(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: LinkContactRequestDto
    ): Response<Unit>

    @DELETE("api/contacts/{id}/link")
    suspend fun unlinkContact(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): Response<Unit>
    @PUT("api/contacts/{id}/priority")
    suspend fun makeDefaultContact(
        @Header("Authorization")
        authorization: String,

        @Path("id")
        id: Long

    ): Response<Unit>
}
