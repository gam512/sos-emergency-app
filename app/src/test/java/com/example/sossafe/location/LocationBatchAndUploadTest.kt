package com.example.sossafe.location

import com.example.sossafe.core.contract.InMemorySosOutbox
import com.example.sossafe.core.contract.LocationSample
import com.example.sossafe.data.remote.AckSosRequestDto
import com.example.sossafe.data.remote.AckSosResponseDto
import com.example.sossafe.data.remote.ContactDto
import com.example.sossafe.data.remote.ContactsResponseDto
import com.example.sossafe.data.remote.CreateSosRequestDto
import com.example.sossafe.data.remote.CreateSosResponseDto
import com.example.sossafe.data.remote.EndSosRequestDto
import com.example.sossafe.data.remote.EndSosResponseDto
import com.example.sossafe.data.remote.RecipientViewResponseDto
import com.example.sossafe.data.remote.ReportDeliveryRequestDto
import com.example.sossafe.data.remote.ReportDeliveryResponseDto
import com.example.sossafe.data.remote.SosApiService
import com.example.sossafe.data.remote.SosEventDetailResponseDto
import com.example.sossafe.data.remote.SosHistoryPageDto
import com.example.sossafe.data.remote.UpdateFcmTokenRequestDto
import com.example.sossafe.data.remote.UploadLocationsRequestDto
import com.example.sossafe.data.remote.UploadLocationsResponseDto
import com.example.sossafe.data.remote.UpsertContactRequestDto
import com.example.sossafe.data.repository.DefaultSosRepository
import com.example.sossafe.data.repository.UploadLocationOutcome
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class LocationBatchAndUploadTest {

    private fun sample(lat: Double) = LocationSample(
        latitude = lat,
        longitude = 106.7,
        accuracyMeters = 5f,
        batteryPercent = 80,
        recordedAtIso = "2026-12-16T12:30:00.000Z",
    )

    @Test
    fun batchAccumulator_flushesOnMaxSizeOrTimeWindowAndClearsOnStop() {
        val acc = LocationBatchAccumulator(maxBatchSize = 3, maxIntervalMs = 15_000L)

        assertNull(acc.add(sample(10.1), nowMs = 1_000L))
        assertNull(acc.add(sample(10.2), nowMs = 6_000L))
        val batch1 = acc.add(sample(10.3), nowMs = 11_000L)
        assertNotNull(batch1)
        assertEquals(3, batch1!!.size)

        // Xả theo ngưỡng thời gian dù chưa đủ 3 mẫu
        assertNull(acc.add(sample(10.4), nowMs = 20_000L))
        val batch2 = acc.add(sample(10.5), nowMs = 36_000L)
        assertNotNull(batch2)
        assertEquals(2, batch2!!.size)

        // Dừng chia sẻ -> clear bỏ mẫu chưa gửi
        assertNull(acc.add(sample(10.6), nowMs = 40_000L))
        acc.clear()
        assertTrue(acc.drain().isEmpty())
    }

    @Test
    fun repository_uploadLocationBatchQueuesOfflineOnNetworkFailureAndLocalEvent() = runTest {
        val outbox = InMemorySosOutbox()
        val api = StubLocationApi(onUpload = { _, _, _ -> throw IOException("Offline") })
        val repo = DefaultSosRepository(
            apiService = api,
            sosOutbox = outbox,
            json = Json { ignoreUnknownKeys = true },
            retryMaxAttempts = 1,
            delayFn = {},
        )

        val offlineOutcome = repo.uploadLocationBatch(
            eventId = "sos-123",
            idempotencyKey = "batch-1",
            samples = listOf(sample(10.77)),
        )
        assertTrue(offlineOutcome is UploadLocationOutcome.QueuedOffline)

        val localOutcome = repo.uploadLocationBatch(
            eventId = "${DefaultSosRepository.LOCAL_EVENT_PREFIX}abc",
            idempotencyKey = "batch-2",
            samples = listOf(sample(10.78)),
        )
        assertTrue(localOutcome is UploadLocationOutcome.QueuedOffline)
        assertEquals(2, outbox.observeSnapshot().value.pendingLocationBatches.size)
    }

    @Test
    fun repository_uploadLocationBatchReturnsEventAlreadyEndedOn409() = runTest {
        val outbox = InMemorySosOutbox()
        val api = StubLocationApi(
            onUpload = { _, _, _ ->
                Response.error(409, "{}".toResponseBody("application/json".toMediaType()))
            },
        )
        val repo = DefaultSosRepository(
            apiService = api,
            sosOutbox = outbox,
            json = Json { ignoreUnknownKeys = true },
            delayFn = {},
        )

        val outcome = repo.uploadLocationBatch(
            eventId = "sos-ended",
            idempotencyKey = "batch-3",
            samples = listOf(sample(10.77)),
        )
        assertEquals(UploadLocationOutcome.EventAlreadyEnded, outcome)
        assertEquals(0, outbox.observeSnapshot().value.pendingLocationBatches.size)
    }

    private class StubLocationApi(
        private val onUpload: suspend (String, String, UploadLocationsRequestDto) -> Response<UploadLocationsResponseDto>,
    ) : SosApiService {
        override suspend fun uploadLocations(
            eventId: String,
            idempotencyKey: String,
            body: UploadLocationsRequestDto,
        ): Response<UploadLocationsResponseDto> = onUpload(eventId, idempotencyKey, body)

        override suspend fun createSos(idempotencyKey: String, body: CreateSosRequestDto): Response<CreateSosResponseDto> = error("unused")
        override suspend fun endSos(eventId: String, idempotencyKey: String, body: EndSosRequestDto): Response<EndSosResponseDto> = error("unused")
        override suspend fun getSosDetail(eventId: String): Response<SosEventDetailResponseDto> = error("unused")
        override suspend fun getSosHistory(filter: String, page: Int, pageSize: Int): Response<SosHistoryPageDto> = error("unused")
        override suspend fun getContacts(): Response<ContactsResponseDto> = error("unused")
        override suspend fun createContact(body: UpsertContactRequestDto): Response<ContactDto> = error("unused")
        override suspend fun updateContact(contactId: String, body: UpsertContactRequestDto): Response<ContactDto> = error("unused")
        override suspend fun deleteContact(contactId: String): Response<Unit> = error("unused")
        override suspend fun updateFcmToken(body: UpdateFcmTokenRequestDto): Response<Unit> = error("unused")
        override suspend fun reportDelivery(eventId: String, recipientId: String, idempotencyKey: String, body: ReportDeliveryRequestDto): Response<ReportDeliveryResponseDto> = error("unused")
        override suspend fun acknowledgeSos(eventId: String, idempotencyKey: String, body: AckSosRequestDto): Response<AckSosResponseDto> = error("unused")
        override suspend fun getRecipientView(eventId: String): Response<RecipientViewResponseDto> = error("unused")
    }
}
