package com.example.sossafe.core.contract

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractFakesTest {

    @Test
    fun inMemorySosOutbox_deduplicatesByIdempotencyKey() = runTest {
        val outbox = InMemorySosOutbox()
        val item = PendingSosCreate(
            idempotencyKey = "idem-1",
            localEventId = "local-1",
            emergencyType = "ACCIDENT",
            message = "Cần hỗ trợ",
            recipientContactIds = listOf("contact-1"),
            recipientPhones = listOf("+84901234123"),
            createdAtIso = "2026-12-16T12:00:00Z",
        )

        outbox.enqueueSosCreate(item)
        outbox.enqueueSosCreate(item)

        assertEquals(1, outbox.observePendingCount().first())
        assertEquals(1, outbox.observeSnapshot().value.pendingCreates.size)
    }

    @Test
    fun inMemorySosOutbox_keepsLatestFcmTokenPerDevice() = runTest {
        val outbox = InMemorySosOutbox()
        outbox.enqueueFcmTokenSync(
            PendingFcmTokenSync(
                fcmToken = "token-old",
                deviceId = "dev-1",
                updatedAtIso = "2026-12-16T12:00:00Z",
            ),
        )
        outbox.enqueueFcmTokenSync(
            PendingFcmTokenSync(
                fcmToken = "token-new",
                deviceId = "dev-1",
                updatedAtIso = "2026-12-16T12:01:00Z",
            ),
        )

        val tokens = outbox.observeSnapshot().value.pendingFcmTokens
        assertEquals(1, tokens.size)
        assertEquals("token-new", tokens.first().fcmToken)
    }

    @Test
    fun inMemoryAuthTokenProvider_updatesAndClearsLoginState() = runTest {
        val provider = InMemoryAuthTokenProvider()
        assertFalse(provider.isLoggedIn().first())
        assertNull(provider.getAccessToken())

        provider.saveTokens(
            AuthTokens(
                accessToken = "access-123",
                refreshToken = "refresh-456",
                userId = "usr-1",
            ),
        )
        assertTrue(provider.isLoggedIn().first())
        assertEquals("access-123", provider.getAccessToken())
        assertEquals("usr-1", provider.getCurrentUserId())

        provider.clearTokens()
        assertFalse(provider.isLoggedIn().first())
        assertNull(provider.getRefreshToken())
    }
}
