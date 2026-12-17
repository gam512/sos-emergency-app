package com.example.sossafe.security

import android.content.Context
import com.example.sossafe.core.contract.LocationPermissionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ShakeSensitivity(
    val label: String,
    val description: String,
    val thresholdMps2: Float,
) {
    LOW(
        label = "Thấp (ít nhầm nhất)",
        description = "Cần lắc mạnh rõ ràng 3 lần liên tiếp",
        thresholdMps2 = 18.5f,
    ),
    MEDIUM(
        label = "Tiêu chuẩn",
        description = "Cân bằng giữa nhạy và chống kích hoạt nhầm",
        thresholdMps2 = 15.0f,
    ),
    HIGH(
        label = "Nhạy",
        description = "Phản hồi nhanh, nên cẩn thận khi chạy bộ",
        thresholdMps2 = 12.2f,
    ),
}

/**
 * Toàn bộ tùy chọn bảo vệ & cử chỉ phía thiết bị (SD07, SD14, SD20, FR15).
 */
data class ProtectionSettings(
    val holdSosEnabled: Boolean = true,
    val shakeToSosEnabled: Boolean = true,
    val shakeSensitivity: ShakeSensitivity = ShakeSensitivity.MEDIUM,
    val quickNotificationSosEnabled: Boolean = true,
    /**
     * Tùy chọn nút nguồn 5 lần: mặc định TẮT vì Android 12+ chiếm quyền nút nguồn cho SOS hệ thống.
     * Chỉ mang tính hỗ trợ bổ sung tốt nhất có thể (best-effort) thông qua sự kiện bật/tắt màn hình.
     */
    val powerButtonBestEffortEnabled: Boolean = false,
    val alwaysOnProtectionEnabled: Boolean = false,
    val preciseGpsPreferred: Boolean = true,
    val recordAudioEnabled: Boolean = false,
    val audioConsentGranted: Boolean = false,
    val batterySaverEnabled: Boolean = true,
    val disguiseModeEnabled: Boolean = false,
    val countdownSeconds: Int = 5,
)

/**
 * Lưu trữ cục bộ các cấu hình bảo vệ bằng SharedPreferences để giữ trạng thái qua lần khởi động lại
 * và không mất state khi chuyển tab (khắc phục lỗi cũ ở GesturesScreen / SettingsScreen).
 */
interface ProtectionSettingsStore {
    val settings: StateFlow<ProtectionSettings>
    fun update(transform: (ProtectionSettings) -> ProtectionSettings)
}

class SharedPrefsProtectionSettingsStore(
    context: Context,
    prefsName: String = "sossafe_protection_settings",
) : ProtectionSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    override val settings: StateFlow<ProtectionSettings> = _settings.asStateFlow()

    override fun update(transform: (ProtectionSettings) -> ProtectionSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
    }

    private fun load(): ProtectionSettings {
        val sensitivityName = prefs.getString(KEY_SHAKE_SENSITIVITY, ShakeSensitivity.MEDIUM.name)
        val sensitivity = runCatching { ShakeSensitivity.valueOf(sensitivityName ?: "") }
            .getOrDefault(ShakeSensitivity.MEDIUM)
        val countdown = prefs.getInt(KEY_COUNTDOWN_SECONDS, 5).let {
            if (it in setOf(3, 5, 10)) it else 5
        }
        return ProtectionSettings(
            holdSosEnabled = prefs.getBoolean(KEY_HOLD_SOS, true),
            shakeToSosEnabled = prefs.getBoolean(KEY_SHAKE_SOS, true),
            shakeSensitivity = sensitivity,
            quickNotificationSosEnabled = prefs.getBoolean(KEY_QUICK_NOTIF_SOS, true),
            powerButtonBestEffortEnabled = prefs.getBoolean(KEY_POWER_BTN, false),
            alwaysOnProtectionEnabled = prefs.getBoolean(KEY_ALWAYS_ON, false),
            preciseGpsPreferred = prefs.getBoolean(KEY_PRECISE_GPS, true),
            recordAudioEnabled = prefs.getBoolean(KEY_RECORD_AUDIO, false),
            audioConsentGranted = prefs.getBoolean(KEY_AUDIO_CONSENT, false),
            batterySaverEnabled = prefs.getBoolean(KEY_BATTERY_SAVER, true),
            disguiseModeEnabled = prefs.getBoolean(KEY_DISGUISE, false),
            countdownSeconds = countdown,
        )
    }

    private fun save(s: ProtectionSettings) {
        prefs.edit()
            .putBoolean(KEY_HOLD_SOS, s.holdSosEnabled)
            .putBoolean(KEY_SHAKE_SOS, s.shakeToSosEnabled)
            .putString(KEY_SHAKE_SENSITIVITY, s.shakeSensitivity.name)
            .putBoolean(KEY_QUICK_NOTIF_SOS, s.quickNotificationSosEnabled)
            .putBoolean(KEY_POWER_BTN, s.powerButtonBestEffortEnabled)
            .putBoolean(KEY_ALWAYS_ON, s.alwaysOnProtectionEnabled)
            .putBoolean(KEY_PRECISE_GPS, s.preciseGpsPreferred)
            .putBoolean(KEY_RECORD_AUDIO, s.recordAudioEnabled)
            .putBoolean(KEY_AUDIO_CONSENT, s.audioConsentGranted)
            .putBoolean(KEY_BATTERY_SAVER, s.batterySaverEnabled)
            .putBoolean(KEY_DISGUISE, s.disguiseModeEnabled)
            .putInt(KEY_COUNTDOWN_SECONDS, s.countdownSeconds)
            .apply()
    }

    companion object {
        private const val KEY_HOLD_SOS = "hold_sos"
        private const val KEY_SHAKE_SOS = "shake_sos"
        private const val KEY_SHAKE_SENSITIVITY = "shake_sensitivity"
        private const val KEY_QUICK_NOTIF_SOS = "quick_notif_sos"
        private const val KEY_POWER_BTN = "power_btn_best_effort"
        private const val KEY_ALWAYS_ON = "always_on"
        private const val KEY_PRECISE_GPS = "precise_gps"
        private const val KEY_RECORD_AUDIO = "record_audio"
        private const val KEY_AUDIO_CONSENT = "audio_consent"
        private const val KEY_BATTERY_SAVER = "battery_saver"
        private const val KEY_DISGUISE = "disguise_mode"
        private const val KEY_COUNTDOWN_SECONDS = "countdown_seconds"
    }
}

class InMemoryProtectionSettingsStore(
    initial: ProtectionSettings = ProtectionSettings(),
) : ProtectionSettingsStore {
    private val _settings = MutableStateFlow(initial)
    override val settings: StateFlow<ProtectionSettings> = _settings.asStateFlow()

    override fun update(transform: (ProtectionSettings) -> ProtectionSettings) {
        _settings.update(transform)
    }
}

data class ProtectionScoreBreakdown(
    val score: Int,
    val ratingLabel: String,
    val suggestions: List<String>,
)

/**
 * Tính điểm bảo vệ thực tế (0..100) thay thế con số hardcode 96 ở SettingsScreen (SD14).
 */
object ProtectionScoreCalculator {
    fun calculate(
        settings: ProtectionSettings,
        pinState: PinConfigState,
        locationPermission: LocationPermissionLevel,
        hasNotificationPermission: Boolean,
        hasRecordAudioPermission: Boolean,
        emergencyContactCount: Int,
    ): ProtectionScoreBreakdown {
        var score = 0
        val suggestions = mutableListOf<String>()

        if (pinState.hasSafePin) {
            score += 20
        } else {
            suggestions.add("Thiết lập PIN an toàn để chống hủy nhầm SOS")
        }

        if (pinState.hasDuressPin) {
            score += 10
        } else {
            suggestions.add("Cân nhắc cài thêm PIN ép buộc (SD15)")
        }

        when (locationPermission) {
            LocationPermissionLevel.PRECISE -> score += 20
            LocationPermissionLevel.APPROXIMATE_ONLY -> {
                score += 12
                suggestions.add("Bật Vị trí chính xác để định vị tốt hơn")
            }
            LocationPermissionLevel.NONE -> suggestions.add("Cấp quyền Vị trí để chia sẻ tọa độ khi SOS")
        }

        if (hasNotificationPermission) {
            score += 15
        } else {
            suggestions.add("Cấp quyền Thông báo để nhận cảnh báo và nút SOS nhanh")
        }

        if (emergencyContactCount > 0) {
            score += 15
        } else {
            suggestions.add("Thêm ít nhất 1 liên hệ khẩn cấp")
        }

        if (settings.alwaysOnProtectionEnabled && (settings.shakeToSosEnabled || settings.quickNotificationSosEnabled)) {
            score += 10
        } else {
            suggestions.add("Bật Bảo vệ luôn bật để dùng lắc 3 lần & nút SOS trên thông báo")
        }

        if (settings.recordAudioEnabled && settings.audioConsentGranted && hasRecordAudioPermission) {
            score += 10
        } else if (settings.recordAudioEnabled && !hasRecordAudioPermission) {
            suggestions.add("Cấp quyền Micro để ghi âm bằng chứng hoạt động")
        }

        val clamped = score.coerceIn(0, 100)
        val rating = when {
            clamped >= 85 -> "Cấu hình rất tốt"
            clamped >= 60 -> "Mức bảo vệ khá tốt"
            clamped >= 35 -> "Cần bổ sung thiết lập"
            else -> "Chưa sẵn sàng bảo vệ"
        }
        return ProtectionScoreBreakdown(
            score = clamped,
            ratingLabel = rating,
            suggestions = suggestions,
        )
    }
}
