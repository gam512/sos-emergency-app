package com.example.sossafe.security

import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.core.contract.PinVerifyResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PinManagerTest {

    @Test
    fun savePins_validatesFormatConfirmationAndDistinctDuressPin() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manager = PinManager(
            blobStore = InMemoryEncryptedBlobStore(),
            cryptoBox = InMemoryAesGcmCryptoBox(),
            cryptoEngine = PinCryptoEngine(iterations = 1_000),
            computeDispatcher = dispatcher,
        )

        // PIN quá ngắn
        assertTrue(manager.savePins("123", "123", null, null) is PinSaveOutcome.ValidationError)
        // Không khớp xác nhận
        assertTrue(manager.savePins("1234", "1235", null, null) is PinSaveOutcome.ValidationError)
        // PIN ép buộc trùng PIN an toàn (SD15)
        assertTrue(manager.savePins("2468", "2468", "2468", "2468") is PinSaveOutcome.ValidationError)
        // Xác nhận PIN ép buộc không khớp
        assertTrue(manager.savePins("2468", "2468", "9753", "9754") is PinSaveOutcome.ValidationError)
    }

    @Test
    fun saveAndVerifyPins_hashesAndEncryptsWithoutPlaintextStorage() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = InMemoryEncryptedBlobStore()
        val manager = PinManager(
            blobStore = store,
            cryptoBox = InMemoryAesGcmCryptoBox(),
            cryptoEngine = PinCryptoEngine(iterations = 1_000),
            computeDispatcher = dispatcher,
        )

        assertEquals(PinVerifyResult.NotConfigured, manager.verifyPin("2468"))

        val saveOutcome = manager.savePins("2468", "2468", "9753", "9753")
        assertEquals(PinSaveOutcome.Saved, saveOutcome)
        assertTrue(manager.state.value.hasSafePin)
        assertTrue(manager.state.value.hasDuressPin)

        // Tuyệt đối không chứa chuỗi PIN thô trong blob lưu trữ
        val storedBlob = store.readBase64() ?: ""
        assertFalse(storedBlob.contains("2468"))
        assertFalse(storedBlob.contains("9753"))

        assertEquals(PinVerifyResult.Verified, manager.verifyPin("2468"))
        assertEquals(PinVerifyResult.Duress, manager.verifyPin("9753"))
        assertEquals(PinVerifyResult.Invalid, manager.verifyPin("0000"))

        manager.clearPins()
        assertFalse(manager.state.value.hasSafePin)
        assertEquals(PinVerifyResult.NotConfigured, manager.verifyPin("2468"))
    }

    @Test
    fun verifyPin_locksOutAfterMaxFailedAttemptsAndRecoversAfterCooldown() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var nowMs = 1_000_000L
        val manager = PinManager(
            blobStore = InMemoryEncryptedBlobStore(),
            cryptoBox = InMemoryAesGcmCryptoBox(),
            cryptoEngine = PinCryptoEngine(iterations = 1_000),
            computeDispatcher = dispatcher,
            clockMs = { nowMs },
        )

        assertEquals(PinSaveOutcome.Saved, manager.savePins("1357", "1357", null, null))

        repeat(PinManager.MAX_FAILED_ATTEMPTS - 1) {
            assertEquals(PinVerifyResult.Invalid, manager.verifyPin("9999"))
        }
        // Lần sai thứ 5 kích hoạt khóa tạm 30s
        val lockout = manager.verifyPin("9999")
        assertTrue(lockout is PinVerifyResult.LockedOut)
        assertEquals(30, (lockout as PinVerifyResult.LockedOut).remainingSeconds)

        // Đang khóa thì kể cả nhập PIN đúng cũng vẫn bị chặn
        nowMs += 10_000L
        val stillLocked = manager.verifyPin("1357")
        assertTrue(stillLocked is PinVerifyResult.LockedOut)
        assertEquals(20, (stillLocked as PinVerifyResult.LockedOut).remainingSeconds)

        // Hết 30s → mở khóa và xác thực PIN đúng bình thường
        nowMs += 25_000L
        assertEquals(PinVerifyResult.Verified, manager.verifyPin("1357"))
    }

    @Test
    fun protectionScoreCalculator_reflectsRealSecurityConfiguration() {
        val minimal = ProtectionScoreCalculator.calculate(
            settings = ProtectionSettings(alwaysOnProtectionEnabled = false, recordAudioEnabled = false),
            pinState = PinConfigState(hasSafePin = false, hasDuressPin = false),
            locationPermission = LocationPermissionLevel.NONE,
            hasNotificationPermission = false,
            hasRecordAudioPermission = false,
            emergencyContactCount = 0,
        )
        assertEquals(0, minimal.score)
        assertTrue(minimal.suggestions.isNotEmpty())

        val maximal = ProtectionScoreCalculator.calculate(
            settings = ProtectionSettings(
                alwaysOnProtectionEnabled = true,
                shakeToSosEnabled = true,
                recordAudioEnabled = true,
                audioConsentGranted = true,
            ),
            pinState = PinConfigState(hasSafePin = true, hasDuressPin = true),
            locationPermission = LocationPermissionLevel.PRECISE,
            hasNotificationPermission = true,
            hasRecordAudioPermission = true,
            emergencyContactCount = 3,
        )
        assertEquals(100, maximal.score)
        assertTrue(maximal.suggestions.isEmpty())
    }
}
