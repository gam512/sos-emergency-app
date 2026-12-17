package com.example.sossafe.sensor

import com.example.sossafe.security.ShakeSensitivity
import kotlin.math.abs
import kotlin.math.sqrt

enum class SosTriggerSource(val label: String) {
    BUTTON("Nút SOS"),
    SHAKE("Lắc 3 lần"),
    NOTIFICATION_QUICK_ACTION("Nút SOS thông báo"),
    POWER_BUTTON_BEST_EFFORT("Nút nguồn (thử nghiệm)"),
}

data class ShakeProgress(
    val detectedCount: Int,
    val requiredCount: Int,
    val triggered: Boolean,
    val linearAccelerationMps2: Float,
)

/**
 * Bộ phát hiện lắc 3 lần thuần JVM (chống kích hoạt nhầm theo SD07).
 *
 * Cơ chế chống kích hoạt nhầm:
 * 1. Lọc thông thấp tách trọng lực (gravity) trên từng trục để không bị ảnh hưởng bởi góc cầm máy.
 * 2. Bắt buộc gia tốc tuyến tính phải vượt ngưỡng [thresholdMps2] VÀ giảm xuống dưới ngưỡng yên tĩnh
 *    (`threshold * 0.45`) giữa các lần lắc để 1 cú rơi hoặc va đập đơn lẻ không bị đếm thành 3 lần.
 * 3. Khoảng cách tối thiểu giữa 2 lần lắc ([minShakeIntervalMs]) và cửa sổ thời gian tối đa
 *    ([shakeWindowMs]) để loại bỏ các rung lắc rời rạc khi đi bộ/chạy xe.
 * 4. Thời gian hồi ([triggerCooldownMs]) sau khi kích hoạt để không kích hoạt đúp.
 */
class ShakeDetectorEngine(
    private var thresholdMps2: Float = ShakeSensitivity.MEDIUM.thresholdMps2,
    private val requiredShakeCount: Int = DEFAULT_REQUIRED_SHAKES,
    private val minShakeIntervalMs: Long = DEFAULT_MIN_SHAKE_INTERVAL_MS,
    private val shakeWindowMs: Long = DEFAULT_SHAKE_WINDOW_MS,
    private val triggerCooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    private var gravityInitialized = false
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f

    private var waitingForQuietReset = false
    private var lastShakeTimestampMs = 0L
    private var lastTriggerTimestampMs = Long.MIN_VALUE
    private val shakeTimestamps = ArrayDeque<Long>()

    fun updateSensitivity(sensitivity: ShakeSensitivity) {
        thresholdMps2 = sensitivity.thresholdMps2
        reset()
    }

    fun reset() {
        gravityInitialized = false
        gx = 0f
        gy = 0f
        gz = 0f
        waitingForQuietReset = false
        lastShakeTimestampMs = 0L
        shakeTimestamps.clear()
    }

    fun onAccelerometerSample(
        x: Float,
        y: Float,
        z: Float,
        timestampMs: Long,
    ): ShakeProgress {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) {
            return ShakeProgress(shakeTimestamps.size, requiredShakeCount, false, 0f)
        }

        val linearAccel = computeLinearAcceleration(x, y, z)

        // Xóa các đỉnh lắc đã quá cửa sổ thời gian
        while (shakeTimestamps.isNotEmpty() && timestampMs - shakeTimestamps.first() > shakeWindowMs) {
            shakeTimestamps.removeFirst()
        }

        // Trong thời gian cooldown sau khi vừa kích hoạt SOS thì bỏ qua
        if (lastTriggerTimestampMs != Long.MIN_VALUE &&
            timestampMs - lastTriggerTimestampMs < triggerCooldownMs
        ) {
            return ShakeProgress(0, requiredShakeCount, false, linearAccel)
        }

        val quietThreshold = thresholdMps2 * QUIET_RESET_RATIO
        if (waitingForQuietReset) {
            if (linearAccel <= quietThreshold) {
                waitingForQuietReset = false
            }
            return ShakeProgress(shakeTimestamps.size, requiredShakeCount, false, linearAccel)
        }

        val spacedEnough = lastShakeTimestampMs == 0L ||
            (timestampMs - lastShakeTimestampMs) >= minShakeIntervalMs

        if (linearAccel >= thresholdMps2 && spacedEnough) {
            lastShakeTimestampMs = timestampMs
            waitingForQuietReset = true
            shakeTimestamps.addLast(timestampMs)

            if (shakeTimestamps.size >= requiredShakeCount) {
                shakeTimestamps.clear()
                lastTriggerTimestampMs = timestampMs
                return ShakeProgress(
                    detectedCount = requiredShakeCount,
                    requiredCount = requiredShakeCount,
                    triggered = true,
                    linearAccelerationMps2 = linearAccel,
                )
            }
        }

        return ShakeProgress(
            detectedCount = shakeTimestamps.size,
            requiredCount = requiredShakeCount,
            triggered = false,
            linearAccelerationMps2 = linearAccel,
        )
    }

    private fun computeLinearAcceleration(x: Float, y: Float, z: Float): Float {
        if (!gravityInitialized) {
            gravityInitialized = true
            // Ước lượng ban đầu dựa trên độ lệch so với trọng lực chuẩn 9.81 m/s²
            val rawMag = sqrt(x * x + y * y + z * z)
            val ratio = if (rawMag > 0.001f) STANDARD_GRAVITY / rawMag else 0f
            gx = x * ratio
            gy = y * ratio
            gz = z * ratio
            return abs(rawMag - STANDARD_GRAVITY)
        }
        gx = GRAVITY_ALPHA * gx + (1f - GRAVITY_ALPHA) * x
        gy = GRAVITY_ALPHA * gy + (1f - GRAVITY_ALPHA) * y
        gz = GRAVITY_ALPHA * gz + (1f - GRAVITY_ALPHA) * z

        val lx = x - gx
        val ly = y - gy
        val lz = z - gz
        return sqrt(lx * lx + ly * ly + lz * lz)
    }

    companion object {
        const val DEFAULT_REQUIRED_SHAKES = 3
        const val DEFAULT_MIN_SHAKE_INTERVAL_MS = 280L
        const val DEFAULT_SHAKE_WINDOW_MS = 2_500L
        const val DEFAULT_COOLDOWN_MS = 10_000L
        private const val GRAVITY_ALPHA = 0.8f
        private const val QUIET_RESET_RATIO = 0.45f
        private const val STANDARD_GRAVITY = 9.80665f
    }
}

/**
 * Bộ đếm chuỗi bật/tắt màn hình nhanh (5 lần trong 3.5 giây) — cơ chế best-effort thay cho
 * nút nguồn 5 lần.
 *
 * Lưu ý kỹ thuật quan trọng: Android 12+ và nhiều ROM (Samsung/Xiaomi/Pixel) chiếm quyền
 * 5 lần nhấn nút nguồn cho tính năng Emergency SOS của hệ điều hành, nên bộ đếm này KHÔNG cam kết
 * hoạt động trên mọi thiết bị. Giải pháp thay thế đáng tin cậy là nút SOS ngay trên thông báo nền.
 */
class PowerButtonBurstDetector(
    private val requiredPresses: Int = 5,
    private val windowMs: Long = 3_500L,
    private val minIntervalMs: Long = 120L,
    private val cooldownMs: Long = 10_000L,
) {
    private val timestamps = ArrayDeque<Long>()
    private var lastEventMs = 0L
    private var lastTriggerMs = Long.MIN_VALUE

    fun onScreenToggle(timestampMs: Long): Boolean {
        while (timestamps.isNotEmpty() && timestampMs - timestamps.first() > windowMs) {
            timestamps.removeFirst()
        }
        if (lastTriggerMs != Long.MIN_VALUE && timestampMs - lastTriggerMs < cooldownMs) {
            return false
        }
        if (lastEventMs != 0L && timestampMs - lastEventMs < minIntervalMs) {
            return false
        }
        lastEventMs = timestampMs
        timestamps.addLast(timestampMs)
        if (timestamps.size >= requiredPresses) {
            timestamps.clear()
            lastTriggerMs = timestampMs
            return true
        }
        return false
    }

    fun reset() {
        timestamps.clear()
        lastEventMs = 0L
    }
}
