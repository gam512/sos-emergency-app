package com.example.sossafe.sensor

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.sossafe.security.ProtectionSettings
import com.example.sossafe.security.ProtectionSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ProtectionRuntimeState(
    val isServiceRunning: Boolean = false,
    val hasAccelerometer: Boolean = true,
    val recentShakeCount: Int = 0,
    val lastTriggerSource: SosTriggerSource? = null,
    val lastTriggerEpochMs: Long? = null,
    val statusNotice: String? = null,
)

/**
 * Điều phối vòng đời [SosProtectionService] và đồng bộ trạng thái cảm biến lên UI.
 */
class ProtectionRuntimeCoordinator(
    private val appContext: Context,
    private val settingsStore: ProtectionSettingsStore,
) {
    private val hasAccelSensor: Boolean by lazy {
        val sm = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }

    private val _runtimeState = MutableStateFlow(
        ProtectionRuntimeState(hasAccelerometer = hasAccelSensor),
    )
    val runtimeState: StateFlow<ProtectionRuntimeState> = _runtimeState.asStateFlow()

    fun syncServiceWithSettings(settings: ProtectionSettings = settingsStore.settings.value) {
        val shouldRun = settings.alwaysOnProtectionEnabled &&
            (settings.shakeToSosEnabled || settings.quickNotificationSosEnabled || settings.powerButtonBestEffortEnabled)

        if (shouldRun) {
            startProtectionService()
        } else {
            stopProtectionService()
        }
    }

    fun startProtectionService() {
        val intent = Intent(appContext, SosProtectionService::class.java).apply {
            action = SosProtectionService.ACTION_START_PROTECTION
        }
        try {
            ContextCompat.startForegroundService(appContext, intent)
            _runtimeState.update { it.copy(statusNotice = null) }
        } catch (e: Exception) {
            val message = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                "Hệ điều hành hạn chế khởi chạy dịch vụ nền lúc này. Hãy mở ứng dụng để bật lại bảo vệ nền."
            } else {
                "Không thể bật dịch vụ bảo vệ nền: ${e.localizedMessage ?: "lỗi hệ thống"}."
            }
            _runtimeState.update {
                it.copy(
                    isServiceRunning = false,
                    statusNotice = message,
                )
            }
        }
    }

    fun stopProtectionService() {
        val intent = Intent(appContext, SosProtectionService::class.java).apply {
            action = SosProtectionService.ACTION_STOP_PROTECTION
        }
        runCatching { appContext.stopService(intent) }
        _runtimeState.update {
            it.copy(
                isServiceRunning = false,
                recentShakeCount = 0,
            )
        }
    }

    internal fun onServiceStarted(hasAccelerometer: Boolean) {
        _runtimeState.update {
            it.copy(
                isServiceRunning = true,
                hasAccelerometer = hasAccelerometer,
                statusNotice = if (!hasAccelerometer) {
                    "Thiết bị không có cảm biến gia tốc — hãy dùng nút SOS trên thông báo."
                } else {
                    null
                },
            )
        }
    }

    internal fun onServiceStopped(notice: String? = null) {
        _runtimeState.update {
            it.copy(
                isServiceRunning = false,
                recentShakeCount = 0,
                statusNotice = notice ?: it.statusNotice,
            )
        }
    }

    internal fun onShakeProgress(count: Int) {
        _runtimeState.update { it.copy(recentShakeCount = count) }
    }

    internal fun onSosTriggered(source: SosTriggerSource) {
        _runtimeState.update {
            it.copy(
                recentShakeCount = 0,
                lastTriggerSource = source,
                lastTriggerEpochMs = System.currentTimeMillis(),
                statusNotice = "Đã kích hoạt SOS qua ${source.label}",
            )
        }
    }
}
