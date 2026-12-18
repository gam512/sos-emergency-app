package com.example.sossafe.sos

import com.example.sossafe.DeliveryStatus
import com.example.sossafe.EmergencyType
import com.example.sossafe.data.remote.SosLocationDto
import com.example.sossafe.messaging.SosSmsSender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryStatusMachineTest {

    @Test
    fun validForwardTransitionsAreAllowed() {
        assertTrue(DeliveryStatusMachine.canTransition(DeliveryStatus.QUEUED, DeliveryStatus.SENDING))
        assertTrue(DeliveryStatusMachine.canTransition(DeliveryStatus.SENDING, DeliveryStatus.SENT))
        assertTrue(DeliveryStatusMachine.canTransition(DeliveryStatus.SENT, DeliveryStatus.DELIVERED))
        assertTrue(DeliveryStatusMachine.canTransition(DeliveryStatus.DELIVERED, DeliveryStatus.ACKNOWLEDGED))
        assertTrue(DeliveryStatusMachine.canTransition(DeliveryStatus.SENT, DeliveryStatus.ACKNOWLEDGED))
        assertTrue(DeliveryStatusMachine.canTransition(DeliveryStatus.FAILED, DeliveryStatus.SENDING))
    }

    @Test
    fun backwardRegressionsAreStrictlyBlocked() {
        assertFalse(DeliveryStatusMachine.canTransition(DeliveryStatus.ACKNOWLEDGED, DeliveryStatus.DELIVERED))
        assertFalse(DeliveryStatusMachine.canTransition(DeliveryStatus.ACKNOWLEDGED, DeliveryStatus.SENT))
        assertFalse(DeliveryStatusMachine.canTransition(DeliveryStatus.ACKNOWLEDGED, DeliveryStatus.FAILED))
        assertFalse(DeliveryStatusMachine.canTransition(DeliveryStatus.DELIVERED, DeliveryStatus.SENT))
        assertFalse(DeliveryStatusMachine.canTransition(DeliveryStatus.DELIVERED, DeliveryStatus.QUEUED))
        assertFalse(DeliveryStatusMachine.canTransition(DeliveryStatus.SENT, DeliveryStatus.SENDING))

        assertEquals(
            DeliveryStatus.ACKNOWLEDGED,
            DeliveryStatusMachine.mergeStatus(DeliveryStatus.ACKNOWLEDGED, DeliveryStatus.DELIVERED),
        )
        assertEquals(
            DeliveryStatus.DELIVERED,
            DeliveryStatusMachine.mergeStatus(DeliveryStatus.DELIVERED, DeliveryStatus.SENT),
        )
    }

    @Test
    fun fromApiValueNeverConflatesSentOrDeliveredWithAcknowledged() {
        assertEquals(DeliveryStatus.SENT, DeliveryStatusMachine.fromApiValue("SENT"))
        assertEquals(DeliveryStatus.DELIVERED, DeliveryStatusMachine.fromApiValue("DELIVERED"))
        assertEquals(DeliveryStatus.ACKNOWLEDGED, DeliveryStatusMachine.fromApiValue("ACKNOWLEDGED"))
        assertEquals("Đã gửi (SMS)", DeliveryStatusMachine.displayLabel(DeliveryStatus.SENT, hasAccount = false))
        assertEquals("Đã xác nhận", DeliveryStatusMachine.displayLabel(DeliveryStatus.ACKNOWLEDGED, hasAccount = true))
    }

    @Test
    fun smsBodyIncludesCoordinatesOnlyWhenLocationConsented() {
        val withoutLocation = SosSmsSender.buildSosSmsBody(
            sosEventId = "sos-1",
            emergencyType = EmergencyType.MEDICAL,
            message = "Cần giúp",
            location = null,
            otpCode = "4921",
        )
        assertFalse(withoutLocation.contains("maps.google.com"))
        assertTrue(withoutLocation.contains("4921"))
        assertTrue(withoutLocation.contains("https://sossafe.app/sos/sos-1"))

        val withLocation = SosSmsSender.buildSosSmsBody(
            sosEventId = "sos-1",
            emergencyType = EmergencyType.MEDICAL,
            message = "Cần giúp",
            location = SosLocationDto(
                latitude = 10.775658,
                longitude = 106.700424,
                recordedAt = "2026-12-16T12:00:00Z",
            ),
            otpCode = null,
        )
        assertTrue(withLocation.contains("https://maps.google.com/?q=10.775658,106.700424"))
        assertFalse(withLocation.contains("Ma OTP"))
    }
}
