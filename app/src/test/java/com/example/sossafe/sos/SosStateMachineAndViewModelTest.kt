package com.example.sossafe.sos

import com.example.sossafe.Contact
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.EmergencyType
import com.example.sossafe.core.contract.DeliveryReportChannel
import com.example.sossafe.core.contract.DeliveryReportStatus
import com.example.sossafe.core.contract.InMemorySosOutbox
import com.example.sossafe.core.contract.LocationSample
import com.example.sossafe.data.repository.UploadLocationOutcome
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
import com.example.sossafe.data.remote.SosRecipientDto
import com.example.sossafe.data.remote.UpdateFcmTokenRequestDto
import com.example.sossafe.data.remote.UploadLocationsRequestDto
import com.example.sossafe.data.remote.UploadLocationsResponseDto
import com.example.sossafe.data.remote.UpsertContactRequestDto
import com.example.sossafe.data.repository.CreateSosOutcome
import com.example.sossafe.data.repository.CreateSosParams
import com.example.sossafe.data.repository.DefaultSosRepository
import com.example.sossafe.data.repository.EndSosOutcome
import com.example.sossafe.data.repository.SosRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SosStateMachineAndViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun phaseMachine_enforcesAllowedAndBlockedTransitions() {
        assertTrue(SosPhaseMachine.canTransition(SosEventPhase.IDLE, SosEventPhase.CREATING))
        assertTrue(SosPhaseMachine.canTransition(SosEventPhase.CREATING, SosEventPhase.ACTIVE))
        assertTrue(SosPhaseMachine.canTransition(SosEventPhase.CREATING, SosEventPhase.QUEUED_OFFLINE))
        assertTrue(SosPhaseMachine.canTransition(SosEventPhase.ACTIVE, SosEventPhase.ENDING))
        assertTrue(SosPhaseMachine.canTransition(SosEventPhase.ENDING, SosEventPhase.ENDED))
        assertTrue(SosPhaseMachine.canTransition(SosEventPhase.FAILED, SosEventPhase.CREATING))

        assertFalse(SosPhaseMachine.canTransition(SosEventPhase.IDLE, SosEventPhase.ACTIVE))
        assertFalse(SosPhaseMachine.canTransition(SosEventPhase.ENDED, SosEventPhase.ENDING))
    }

    @Test
    fun viewModel_doubleTriggerOnlyCallsRepositoryOnceWithSameIdempotencyKey() = runTest {
        val outbox = InMemorySosOutbox()
        val fakeRepo = FakeSosRepository(createDelayMs = 100L)
        var counter = 0
        val vm = SosViewModel(
            sosRepository = fakeRepo,
            sosOutbox = outbox,
            idGenerator = { "key-${++counter}" },
        )
        val contacts = listOf(Contact("Mẹ", "0901234123", 1, id = "contact-1"))

        vm.prepareNewSession(EmergencyType.ACCIDENT, contacts, isTestMode = false)
        // Mô phỏng hết đếm ngược + bấm "Bỏ qua đếm ngược" đồng thời
        vm.triggerCreateSos(EmergencyType.ACCIDENT, contacts, isTestMode = false)
        vm.triggerCreateSos(EmergencyType.ACCIDENT, contacts, isTestMode = false)
        advanceUntilIdle()

        assertEquals(1, fakeRepo.createCalls.size)
        assertEquals("key-1", fakeRepo.createCalls.single().idempotencyKey)
        assertEquals(SosEventPhase.ACTIVE, vm.uiState.value.phase)
        assertEquals("4921", vm.uiState.value.otpCode)
        assertNotEquals("8547", vm.uiState.value.otpCode)
        // Trạng thái SENT từ server KHÔNG được hiển thị là ACKNOWLEDGED ("Đã xác nhận")
        val firstRecipient = vm.uiState.value.recipients.single()
        assertEquals(DeliveryStatus.SENT, firstRecipient.status)
        assertEquals("Đã gửi", firstRecipient.statusLabel)
    }

    @Test
    fun viewModel_retryAfterFailureReusesSameIdempotencyKey() = runTest {
        val outbox = InMemorySosOutbox()
        val fakeRepo = FakeSosRepository(
            nextCreateOutcome = CreateSosOutcome.Failure(422, "Payload lỗi", isRetryable = false),
        )
        val vm = SosViewModel(fakeRepo, outbox, idGenerator = { "stable-key-1" })
        val contacts = listOf(Contact("Mẹ", "0901234123", 1, id = "contact-1"))

        vm.prepareNewSession(EmergencyType.MEDICAL, contacts, isTestMode = false)
        vm.triggerCreateSos(EmergencyType.MEDICAL, contacts, isTestMode = false)
        advanceUntilIdle()
        assertEquals(SosEventPhase.FAILED, vm.uiState.value.phase)

        fakeRepo.nextCreateOutcome = null // lần retry thành công
        vm.retryCreateSos()
        advanceUntilIdle()

        assertEquals(2, fakeRepo.createCalls.size)
        assertEquals(fakeRepo.createCalls[0].idempotencyKey, fakeRepo.createCalls[1].idempotencyKey)
        assertEquals(SosEventPhase.ACTIVE, vm.uiState.value.phase)
    }

    @Test
    fun repository_networkFailureEnqueuesToOutboxAndStripsEmergencyNumbers() = runTest {
        val outbox = InMemorySosOutbox()
        val api = StubSosApiService(
            onCreateSos = { _, _ -> throw IOException("No network") },
        )
        val repo = DefaultSosRepository(
            apiService = api,
            sosOutbox = outbox,
            json = Json { ignoreUnknownKeys = true },
            retryMaxAttempts = 3,
            delayFn = {},
        )

        val outcome = repo.createSos(
            CreateSosParams(
                idempotencyKey = "idem-offline-1",
                emergencyType = EmergencyType.FIRE,
                message = "Cháy lớn",
                recipients = listOf(
                    Contact("Mẹ", "0901234123", 1, id = "c1"),
                    Contact("Công an", "113", 2, id = "c-113"),
                ),
                isTestMode = false,
            ),
        )

        assertTrue(outcome is CreateSosOutcome.QueuedOffline)
        assertEquals(3, api.createAttemptCount)
        val queued = outbox.observeSnapshot().value.pendingCreates.single()
        assertEquals("idem-offline-1", queued.idempotencyKey)
        assertEquals(listOf("c1"), queued.recipientContactIds)
        assertEquals(listOf("+84901234123"), queued.recipientPhones)
    }

    @Test
    fun repository_http401And403DoNotRetryAndReturnExpectedOutcome() = runTest {
        val outbox = InMemorySosOutbox()
        val json = Json { ignoreUnknownKeys = true }
        val api401 = StubSosApiService(
            onCreateSos = { _, _ ->
                Response.error(
                    401,
                    """{"error":{"code":"UNAUTHORIZED","message":"Token hết hạn"}}"""
                        .toResponseBody("application/json".toMediaType()),
                )
            },
        )
        val repo401 = DefaultSosRepository(api401, outbox, json, retryMaxAttempts = 3, delayFn = {})

        val res401 = repo401.createSos(
            CreateSosParams("k1", EmergencyType.OTHER, "Help", emptyList(), isTestMode = true),
        )
        assertTrue(res401 is CreateSosOutcome.AuthExpired)
        assertEquals(1, api401.createAttemptCount)
        assertEquals(0, outbox.observeSnapshot().value.totalPendingCount)

        val api403 = StubSosApiService(
            onCreateSos = { _, _ ->
                Response.error(403, "{}".toResponseBody("application/json".toMediaType()))
            },
        )
        val repo403 = DefaultSosRepository(api403, outbox, json, retryMaxAttempts = 3, delayFn = {})
        val res403 = repo403.createSos(
            CreateSosParams("k2", EmergencyType.OTHER, "Help", emptyList(), isTestMode = true),
        )
        assertTrue(res403 is CreateSosOutcome.Forbidden)
        assertEquals(1, api403.createAttemptCount)
    }

    @Test
    fun viewModel_offlineCreateThenEndEnqueuesBothAndResetsCleanly() = runTest {
        val outbox = InMemorySosOutbox()
        val api = StubSosApiService(onCreateSos = { _, _ -> throw IOException("Offline") })
        val repo = DefaultSosRepository(
            apiService = api,
            sosOutbox = outbox,
            json = Json { ignoreUnknownKeys = true },
            retryMaxAttempts = 1,
            delayFn = {},
        )
        val vm = SosViewModel(repo, outbox)
        val contacts = listOf(Contact("Mẹ", "0901234123", 1, id = "c1"))

        vm.prepareNewSession(EmergencyType.DISASTER, contacts, isTestMode = false)
        vm.triggerCreateSos(EmergencyType.DISASTER, contacts, isTestMode = false)
        advanceUntilIdle()

        assertEquals(SosEventPhase.QUEUED_OFFLINE, vm.uiState.value.phase)
        assertNull(vm.uiState.value.otpCode)
        assertEquals(1, outbox.observeSnapshot().value.pendingCreates.size)

        var endedCallbackCalled = false
        vm.endActiveSos(reason = "USER_SAFE") { endedCallbackCalled = true }
        advanceUntilIdle()

        assertTrue(endedCallbackCalled)
        assertEquals(SosEventPhase.ENDED, vm.uiState.value.phase)
        assertEquals(1, outbox.observeSnapshot().value.pendingEnds.size)
    }

    private class FakeSosRepository(
        private val createDelayMs: Long = 0L,
        var nextCreateOutcome: CreateSosOutcome? = null,
    ) : SosRepository {
        val createCalls = mutableListOf<CreateSosParams>()

        override suspend fun createSos(params: CreateSosParams): CreateSosOutcome {
            createCalls += params
            if (createDelayMs > 0) delay(createDelayMs)
            nextCreateOutcome?.let { return it }
            return CreateSosOutcome.Active(
                CreateSosResponseDto(
                    id = "sos-server-1",
                    status = "ACTIVE",
                    emergencyType = params.emergencyType.name,
                    message = params.message,
                    otpCode = "4921",
                    isTestMode = params.isTestMode,
                    createdAt = "2026-12-16T12:30:00.000Z",
                    recipients = listOf(
                        SosRecipientDto(
                            recipientId = "rec-1",
                            contactId = "contact-1",
                            name = "Mẹ",
                            phoneE164 = "+84901234123",
                            hasAccount = true,
                            canAck = true,
                            deliveryStatus = "SENT",
                        ),
                    ),
                ),
            )
        }

        override suspend fun endSos(
            eventId: String,
            idempotencyKey: String,
            reason: String,
        ): EndSosOutcome = EndSosOutcome.Ended(eventId, "2026-12-16T12:35:00.000Z")

        override suspend fun uploadLocationBatch(
            eventId: String,
            idempotencyKey: String,
            samples: List<LocationSample>,
        ): UploadLocationOutcome = UploadLocationOutcome.Uploaded(samples.size)

        override suspend fun getSosDetail(eventId: String): Result<SosEventDetailResponseDto> =
            Result.failure(UnsupportedOperationException("Not used"))

        override suspend fun getSosHistory(
            filter: String,
            page: Int,
            pageSize: Int,
        ): Result<SosHistoryPageDto> = Result.success(SosHistoryPageDto())

        override suspend fun getRecipientView(eventId: String): Result<RecipientViewResponseDto> =
            Result.failure(UnsupportedOperationException("Not used"))

        override suspend fun reportDelivery(
            eventId: String,
            recipientId: String,
            idempotencyKey: String,
            status: DeliveryReportStatus,
            channel: DeliveryReportChannel,
            errorCode: String?,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun acknowledgeSos(
            eventId: String,
            idempotencyKey: String,
            note: String?,
        ): Result<AckSosResponseDto> = Result.failure(UnsupportedOperationException("Not used"))

        override suspend fun updateFcmToken(deviceId: String, fcmToken: String): Result<Unit> =
            Result.success(Unit)

        override suspend fun fetchContacts(): Result<List<Contact>> = Result.success(emptyList())
    }

    private class StubSosApiService(
        private val onCreateSos: suspend (String, CreateSosRequestDto) -> Response<CreateSosResponseDto>,
    ) : SosApiService {
        var createAttemptCount = 0

        override suspend fun createSos(
            idempotencyKey: String,
            body: CreateSosRequestDto,
        ): Response<CreateSosResponseDto> {
            createAttemptCount++
            return onCreateSos(idempotencyKey, body)
        }

        override suspend fun endSos(
            eventId: String,
            idempotencyKey: String,
            body: EndSosRequestDto,
        ): Response<EndSosResponseDto> = Response.success(
            EndSosResponseDto(eventId, "ENDED", body.endedAt),
        )

        override suspend fun uploadLocations(
            eventId: String,
            idempotencyKey: String,
            body: UploadLocationsRequestDto,
        ): Response<UploadLocationsResponseDto> = error("Not used in test")

        override suspend fun getSosDetail(eventId: String): Response<SosEventDetailResponseDto> =
            error("Not used in test")

        override suspend fun getSosHistory(
            filter: String,
            page: Int,
            pageSize: Int,
        ): Response<SosHistoryPageDto> = error("Not used in test")

        override suspend fun getContacts(): Response<ContactsResponseDto> =
            Response.success(ContactsResponseDto())

        override suspend fun createContact(body: UpsertContactRequestDto): Response<ContactDto> =
            error("Not used in test")

        override suspend fun updateContact(
            contactId: String,
            body: UpsertContactRequestDto,
        ): Response<ContactDto> = error("Not used in test")

        override suspend fun deleteContact(contactId: String): Response<Unit> =
            error("Not used in test")

        override suspend fun updateFcmToken(body: UpdateFcmTokenRequestDto): Response<Unit> =
            error("Not used in test")

        override suspend fun reportDelivery(
            eventId: String,
            recipientId: String,
            idempotencyKey: String,
            body: ReportDeliveryRequestDto,
        ): Response<ReportDeliveryResponseDto> = error("Not used in test")

        override suspend fun acknowledgeSos(
            eventId: String,
            idempotencyKey: String,
            body: AckSosRequestDto,
        ): Response<AckSosResponseDto> = error("Not used in test")

        override suspend fun getRecipientView(eventId: String): Response<RecipientViewResponseDto> =
            error("Not used in test")
    }
}
