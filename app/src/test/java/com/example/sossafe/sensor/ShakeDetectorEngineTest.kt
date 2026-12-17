package com.example.sossafe.sensor

import com.example.sossafe.security.ShakeSensitivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShakeDetectorEngineTest {

    @Test
    fun threeDistinctShakesWithinWindow_triggersSos() {
        val engine = ShakeDetectorEngine(thresholdMps2 = ShakeSensitivity.MEDIUM.thresholdMps2)
        // Ổn định trọng lực ban đầu ở trạng thái đứng yên (0, 0, 9.81)
        var t = 1_000L
        repeat(5) {
            engine.onAccelerometerSample(0f, 0f, 9.81f, t)
            t += 50L
        }

        // Lần lắc 1 (đỉnh mạnh rồi quay về yên tĩnh)
        val p1 = engine.onAccelerometerSample(24f, 0f, 9.81f, t)
        assertFalse(p1.triggered)
        assertEquals(1, p1.detectedCount)
        t += 150L
        repeat(4) {
            engine.onAccelerometerSample(0f, 0f, 9.81f, t)
            t += 50L
        }

        // Lần lắc 2
        val p2 = engine.onAccelerometerSample(-24f, 0f, 9.81f, t)
        assertFalse(p2.triggered)
        assertEquals(2, p2.detectedCount)
        t += 150L
        repeat(4) {
            engine.onAccelerometerSample(0f, 0f, 9.81f, t)
            t += 50L
        }

        // Lần lắc 3 → kích hoạt SOS
        val p3 = engine.onAccelerometerSample(26f, 0f, 9.81f, t)
        assertTrue(p3.triggered)
        assertEquals(3, p3.detectedCount)
    }

    @Test
    fun sustainedBumpWithoutQuietReset_doesNotFalseTrigger() {
        val engine = ShakeDetectorEngine(thresholdMps2 = ShakeSensitivity.MEDIUM.thresholdMps2)
        var t = 1_000L
        repeat(5) {
            engine.onAccelerometerSample(0f, 0f, 9.81f, t)
            t += 50L
        }

        // Giữ liên tục mức gia tốc cao không quay về ngưỡng yên tĩnh (giống 1 cú va đập kéo dài)
        var triggered = false
        repeat(6) {
            val res = engine.onAccelerometerSample(25f, 0f, 9.81f, t)
            if (res.triggered) triggered = true
            t += 350L
        }
        assertFalse(triggered)
    }

    @Test
    fun walkingMotionBelowThreshold_neverTriggers() {
        val engine = ShakeDetectorEngine(thresholdMps2 = ShakeSensitivity.MEDIUM.thresholdMps2)
        var t = 1_000L
        repeat(30) { idx ->
            val bounce = if (idx % 2 == 0) 4.5f else -4.5f
            val res = engine.onAccelerometerSample(bounce, 1.5f, 9.81f, t)
            assertFalse(res.triggered)
            t += 350L
        }
    }

    @Test
    fun shakesOutsideTimeWindow_expireAndDoNotAccumulate() {
        val engine = ShakeDetectorEngine(
            thresholdMps2 = ShakeSensitivity.MEDIUM.thresholdMps2,
            shakeWindowMs = 2_500L,
        )
        var t = 1_000L
        repeat(4) {
            engine.onAccelerometerSample(0f, 0f, 9.81f, t)
            t += 50L
        }

        // 2 lần lắc sớm
        engine.onAccelerometerSample(25f, 0f, 9.81f, t)
        t += 400L
        repeat(4) { engine.onAccelerometerSample(0f, 0f, 9.81f, t); t += 50L }
        engine.onAccelerometerSample(25f, 0f, 9.81f, t)

        // Nghỉ 4 giây (> 2.5s window) → 2 lần cũ hết hạn
        t += 4_000L
        repeat(4) { engine.onAccelerometerSample(0f, 0f, 9.81f, t); t += 50L }
        val afterGap = engine.onAccelerometerSample(25f, 0f, 9.81f, t)
        assertFalse(afterGap.triggered)
        assertEquals(1, afterGap.detectedCount)
    }

    @Test
    fun cooldownPreventsImmediateRetrigger() {
        val engine = ShakeDetectorEngine(
            thresholdMps2 = ShakeSensitivity.HIGH.thresholdMps2,
            triggerCooldownMs = 10_000L,
        )
        var t = 1_000L
        repeat(4) { engine.onAccelerometerSample(0f, 0f, 9.81f, t); t += 50L }

        fun shakeOnce(): ShakeProgress {
            val res = engine.onAccelerometerSample(25f, 0f, 9.81f, t)
            t += 150L
            repeat(5) { engine.onAccelerometerSample(0f, 0f, 9.81f, t); t += 50L }
            return res
        }

        assertFalse(shakeOnce().triggered)
        assertFalse(shakeOnce().triggered)
        assertTrue(shakeOnce().triggered)

        // Trong vòng 10s cooldown: lắc thêm 3 lần vẫn không kích hoạt đúp
        assertFalse(shakeOnce().triggered)
        assertFalse(shakeOnce().triggered)
        assertFalse(shakeOnce().triggered)
    }

    @Test
    fun powerButtonBurstDetector_triggersOnFiveRapidTogglesAndRespectsCooldown() {
        val detector = PowerButtonBurstDetector(requiredPresses = 5, windowMs = 3_500L)
        var t = 10_000L
        repeat(4) {
            assertFalse(detector.onScreenToggle(t))
            t += 300L
        }
        assertTrue(detector.onScreenToggle(t))

        // Trong thời gian cooldown không kích hoạt lại ngay
        repeat(5) {
            t += 300L
            assertFalse(detector.onScreenToggle(t))
        }
    }
}
