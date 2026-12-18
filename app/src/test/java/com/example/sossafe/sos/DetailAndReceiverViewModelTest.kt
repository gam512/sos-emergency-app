package com.example.sossafe.sos

import com.example.sossafe.Contact
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.core.contract.DeliveryReportChannel
import com.example.sossafe.core.contract.DeliveryReportStatus
import com.example.sossafe.core.contract.LocationSample
import com.example.sossafe.data.remote.AckSosResponseDto
import com.example.sossafe.data.remote.RecipientViewResponseDto
import com.example.sossafe.data.remote.SenderInfoDto
import com.example.sossafe.data.remote.SosEventDetailResponseDto
import com.example.sossafe.data.remote.SosHistoryPageDto
import com.example.sossafe.data.remote.SosLocationDto
import com.example.sossafe.data.remote.SosRecipientDto
import com.example.sossafe.data.repository.ApiHttpException
import com.example.sossafe.data.repository.CreateSosOutcome
import com.example.sossafe.data.repository.CreateSosParams
import com.example.sossafe.data.repository.EndSosOutcome
import com.example.sossafe.data.repository.SosRepository
import com.example.sossafe.data.repository.UploadLocationOutcome
import com.example.sossafe.messaging.SosRealtimeBus
import com.example.sossafe.messaging.SosRealtimeEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DetailAndReceiverViewModelTest {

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
    fun receiverViewModel_setsAuthRequiredOn401() = runTest {
        val repo = FakeDetailRepo(
            recipientViewResult = Result.failure(ApiHttpException(401, "Chưa đăng nhập")),
        )
        val vm = ReceiverViewModel(eventId = "sos-401", sosRepository = repo)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.authRequired)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun receiverViewModel_acknowledgeSendsOnceAndUpdatesStatusToAcknowledged() = runTest {
        val repo = FakeDetailRepo(
            recipientViewResult = Result.success(sampleRecipientView(status = "ACTIVE")),
        )
        val vm = ReceiverViewModel(
            eventId = "sos-100",
            sosRepository = repo,
            idGenerator = { "ack-key-1" },
        )
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isEventEnded)
        assertEquals(DeliveryStatus.DELIVERED, vm.uiState.value.myDeliveryStatus)

        // Bấm xác nhận 2 lần -> chỉ gửi đúng 1 request với cùng Idempotency-Key
        vm.acknowledge()
        vm.acknowledge()
        advanceUntilIdle()

        assertEquals(1, repo.ackCallCount)
        assertEquals("ack-key-1", repo.lastAckKey)
        assertEquals(DeliveryStatus.ACKNOWLEDGED, vm.uiState.value.myDeliveryStatus)
        assertTrue(vm.uiState.value.hasAcknowledged)
    }

    @Test
    fun receiverViewModel_blocksAckWhenEventEndedOrRealtimeEndedArrives() = runTest {
        val bus = SosRealtimeBus()
        val repo = FakeDetailRepo(
            recipientViewResult = Result.success(sampleRecipientView(status = "ACTIVE")),
        )
        val vm = ReceiverViewModel(eventId = "sos-200", sosRepository = repo, sosRealtimeBus = bus)
        advanceUntilIdle()

        // Máy A kết thúc SOS -> FCM đẩy SOS_ENDED qua bus
        repo.recipientViewResult = Result.success(sampleRecipientView(status = "ENDED"))
        bus.emit(SosRealtimeEvent.RemoteRefreshRequested("sos-200", "SOS_ENDED"))
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isEventEnded)
        vm.acknowledge()
        advanceUntilIdle()
        assertEquals(0, repo.ackCallCount)
    }

    @Test
    fun detailViewModel_loadsDetailAndEndsEventCleanly() = runTest {
        val bus = SosRealtimeBus()
        val repo = FakeDetailRepo(
            detailResult = Result.success(
                SosEventDetailResponseDto(
                    id = "sos-300",
                    status = "ACTIVE",
                    emergencyType = "FIRE",
                    message = "Cháy chung cư",
                    otpCode = "7741",
                    createdAt = "2026-12-16T12:00:00Z",
                    recipients = listOf(
                        SosRecipientDto(
                            recipientId = "rec-1",
                            contactId = "c1",
                            name = "Mẹ",
                            phoneE164 = "+84901234123",
                            hasAccount = true,
                            canAck = true,
                            deliveryStatus = "SENT",
                        ),
                    ),
                ),
            ),
        )
        val vm = SosEventDetailViewModel(
            eventId = "sos-300",
            sosRepository = repo,
            sosRealtimeBus = bus,
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isActive)
        assertEquals("7741", vm.uiState.value.otpCode)
        assertEquals(DeliveryStatus.SENT, vm.uiState.value.recipients.single().status)

        // Cập nhật DELIVERED qua bus -> tiến lên DELIVERED
        bus.emit(
            SosRealtimeEvent.RecipientStatusUpdated(
                sosEventId = "sos-300",
                recipientId = "rec-1",
                status = DeliveryStatus.DELIVERED,
                channel = DeliveryReportChannel.FCM,
            ),
        )
        advanceUntilIdle()
        assertEquals(DeliveryStatus.DELIVERED, vm.uiState.value.recipients.single().status)

        // Kết thúc sự kiện
        vm.endEvent("USER_SAFE")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isActive)
        assertEquals(1, repo.endCallCount)
    }

    private fun sampleRecipientView(status: String) = RecipientViewResponseDto(
        id = "sos-100",
        status = status,
        emergencyType = "ACCIDENT",
        message = "Tai nạn giao thông",
        createdAt = "2026-12-16T12:30:00Z",
        endedAt = if (status == "ENDED") "2026-12-16T12:40:00Z" else null,
        sender = SenderInfoDto("u1", "Thanh Hải", "+84909999888"),
        latestLocation = SosLocationDto(10.775, 106.700, 6f, "Quận 1", 82, "2026-12-16T12:31:00Z"),
        myRecipientId = "rec-1",
        myDeliveryStatus = "DELIVERED",
    )

    private class FakeDetailRepo(
        var detailResult: Result<SosEventDetailResponseDto> = Result.failure(IllegalStateException("unused")),
        var recipientViewResult: Result<RecipientViewResponseDto> = Result.failure(IllegalStateException("unused")),
    ) : SosRepository {
        var ackCallCount = 0
        var lastAckKey: String? = null
        var endCallCount = 0

        override suspend fun getSosDetail(eventId: String): Result<SosEventDetailResponseDto> = detailResult
        override suspend fun getRecipientView(eventId: String): Result<RecipientViewResponseDto> = recipientViewResult

        override suspend fun acknowledgeSos(
            eventId: String,
            idempotencyKey: String,
            note: String?,
        ): Result<AckSosResponseDto> {
            ackCallCount++
            lastAckKey = idempotencyKey
            return Result.success(
                AckSosResponseDto(eventId, "rec-1", "ACKNOWLEDGED", "2026-12-16T12:32:00Z"),
            )
        }

        override suspend fun endSos(
            eventId: String,
            idempotencyKey: String,
            reason: String,
        ): EndSosOutcome {
            endCallCount++
            return EndSosOutcome.Ended(eventId, "2026-12-16T12:40:00Z")
        }

        override suspend fun createSos(params: CreateSosParams): CreateSosOutcome = error("unused")
        override suspend fun uploadLocationBatch(eventId: String, idempotencyKey: String, samples: List<LocationSample>): UploadLocationOutcome = error("unused")
        override suspend fun getSosHistory(filter: String, page: Int, pageSize: Int): Result<SosHistoryPageDto> = Result.success(SosHistoryPageDto())
        override suspend fun reportDelivery(eventId: String, recipientId: String, idempotencyKey: String, status: DeliveryReportStatus, channel: DeliveryReportChannel, errorCode: String?): Result<Unit> = Result.success(Unit)
        override suspend fun updateFcmToken(deviceId: String, fcmToken: String): Result<Unit> = Result.success(Unit)
        override suspend fun fetchContacts(): Result<List<Contact>> = Result.success(emptyList())
    }
}
