package com.example.sossafe.core.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyNumberGuardTest {

    @Test
    fun emergencyShortCodes_areAlwaysDetectedEvenWithPrefixesOrFormatting() {
        val emergencyVariants = listOf(
            "113", "114", "115", "112", "911",
            " 113 ", "+84113", "84-115", "*31#113", "#31#114",
        )
        emergencyVariants.forEach { raw ->
            assertTrue("Kỳ vọng nhận diện số khẩn cấp: $raw", EmergencyNumberGuard.isEmergencyNumber(raw))
        }
        assertFalse(EmergencyNumberGuard.isEmergencyNumber("0901234123"))
        assertFalse(EmergencyNumberGuard.isEmergencyNumber("+84901234123"))
    }

    @Test
    fun evaluateSmsTarget_alwaysBlocksEmergencyNumbersEvenOutsideTestMode() {
        listOf("113", "114", "115", "+84113").forEach { number ->
            val decision = EmergencyNumberGuard.evaluateSmsTarget(
                rawPhone = number,
                isTestMode = false,
            )
            assertTrue(decision is PhoneGuardDecision.Blocked)
            assertEquals(
                GuardBlockReason.EMERGENCY_NUMBER_FORBIDDEN,
                (decision as PhoneGuardDecision.Blocked).reason,
            )
        }
    }

    @Test
    fun evaluateSmsTarget_blocksAllNumbersInTestModeByDefault() {
        val decision = EmergencyNumberGuard.evaluateSmsTarget(
            rawPhone = "0901 234 123",
            isTestMode = true,
        )
        assertTrue(decision is PhoneGuardDecision.Blocked)
        assertEquals(
            GuardBlockReason.TEST_MODE_BLOCKED,
            (decision as PhoneGuardDecision.Blocked).reason,
        )
    }

    @Test
    fun evaluateSmsTarget_allowsAllowlistOnlyWhenExplicitlyEnabledInTestMode() {
        val decision = EmergencyNumberGuard.evaluateSmsTarget(
            rawPhone = "0901-234-123",
            isTestMode = true,
            testAllowlist = setOf("+84901234123"),
            allowTestAllowlist = true,
        )
        assertEquals(PhoneGuardDecision.Allowed("+84901234123"), decision)
    }

    @Test
    fun evaluateDialTarget_blocks113InTestModeAndAllowsOutsideTestMode() {
        val blocked = EmergencyNumberGuard.evaluateDialTarget("113", isTestMode = true)
        assertTrue(blocked is PhoneGuardDecision.Blocked)
        assertEquals(
            GuardBlockReason.EMERGENCY_NUMBER_FORBIDDEN,
            (blocked as PhoneGuardDecision.Blocked).reason,
        )

        val allowed = EmergencyNumberGuard.evaluateDialTarget("113", isTestMode = false)
        assertEquals(PhoneGuardDecision.Allowed("113"), allowed)
    }

    @Test
    fun normalizePhoneE164_convertsVietnamesePhonesConsistently() {
        assertEquals("+84901234123", EmergencyNumberGuard.normalizePhoneE164("0901 234 123"))
        assertEquals("+84901234123", EmergencyNumberGuard.normalizePhoneE164("84901234123"))
        assertEquals("+84901234123", EmergencyNumberGuard.normalizePhoneE164("+84 901-234-123"))
    }
}
