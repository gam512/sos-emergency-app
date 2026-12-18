package com.example.sossafe.sensor

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.sossafe.MainActivity
import com.example.sossafe.R
import com.example.sossafe.SosApplication
import com.example.sossafe.location.DeviceTelemetry
import com.example.sossafe.messaging.SosRealtimeEvent
import com.example.sossafe.security.ProtectionSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground Service bảo vệ nền cho cảm biến lắc 3 lần + nút SOS nhanh trên thanh thông báo
 * (giải pháp thay thế đáng tin cậy cho 5 lần nhấn nút nguồn trên Android 12+).
 *
 * - Sử dụng `foregroundServiceType="specialUse"` (khai báo rõ trong Manifest).
 * - Hiển thị thông báo minh bạch liên tục kèm 2 nút: **"Kích hoạt SOS ngay"** và **"Tắt bảo vệ"**.
 * - Tôn trọng chế độ tiết kiệm pin (giảm tần số đọc cảm biến khi pin <= 15%).
 */
class SosProtectionService : Service(), SensorEventListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var settingsJob: Job? = null

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var sensorRegistered = false
    private var screenReceiverRegistered = false

    private val shakeDetector = ShakeDetectorEngine()
    private val powerButtonDetector = PowerButtonBurstDetector()

    private val screenToggleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            if (action != Intent.ACTION_SCREEN_ON && action != Intent.ACTION_SCREEN_OFF) return
            val container = (application as SosApplication).container
            if (!container.protectionSettingsStore.settings.value.powerButtonBestEffortEnabled) return
            if (powerButtonDetector.onScreenToggle(System.currentTimeMillis())) {
                dispatchGestureTrigger(SosTriggerSource.POWER_BUTTON_BEST_EFFORT)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as SosApplication).container
        when (intent?.action) {
            ACTION_STOP_PROTECTION -> {
                container.protectionSettingsStore.update { it.copy(alwaysOnProtectionEnabled = false) }
                cleanupListeners()
                container.protectionRuntimeCoordinator.onServiceStopped("Đã tắt bảo vệ nền từ thông báo.")
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_PROTECTION, null -> {
                val settings = container.protectionSettingsStore.settings.value
                try {
                    val notification = buildProtectionNotification(settings)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (e: Exception) {
                    container.protectionRuntimeCoordinator.onServiceStopped(
                        "Không thể khởi động dịch vụ bảo vệ nền: ${e.localizedMessage ?: "hạn chế hệ thống"}.",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                container.protectionRuntimeCoordinator.onServiceStarted(accelerometer != null)
                observeSettingsAndApply()
                return START_STICKY
            }

            else -> return START_NOT_STICKY
        }
    }

    private fun observeSettingsAndApply() {
        settingsJob?.cancel()
        val container = (application as SosApplication).container
        settingsJob = serviceScope.launch {
            container.protectionSettingsStore.settings.collect { settings ->
                if (!settings.alwaysOnProtectionEnabled) {
                    cleanupListeners()
                    container.protectionRuntimeCoordinator.onServiceStopped()
                    ServiceCompat.stopForeground(this@SosProtectionService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collect
                }
                applySettings(settings)
                updateNotification(settings)
            }
        }
    }

    private fun applySettings(settings: ProtectionSettings) {
        shakeDetector.updateSensitivity(settings.shakeSensitivity)

        if (settings.shakeToSosEnabled && accelerometer != null) {
            val battery = DeviceTelemetry.readBatteryPercent(applicationContext)
            val lowBatterySaver = settings.batterySaverEnabled && battery != null && battery <= 15
            val delay = if (lowBatterySaver) SensorManager.SENSOR_DELAY_NORMAL else SensorManager.SENSOR_DELAY_GAME
            unregisterShakeSensor()
            sensorRegistered = sensorManager?.registerListener(this, accelerometer, delay) == true
        } else {
            unregisterShakeSensor()
        }

        if (settings.powerButtonBestEffortEnabled) {
            registerScreenReceiver()
        } else {
            unregisterScreenReceiver()
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val progress = shakeDetector.onAccelerometerSample(
            x = event.values[0],
            y = event.values[1],
            z = event.values[2],
            timestampMs = System.currentTimeMillis(),
        )
        val container = (application as SosApplication).container
        container.protectionRuntimeCoordinator.onShakeProgress(progress.detectedCount)
        if (progress.triggered) {
            dispatchGestureTrigger(SosTriggerSource.SHAKE)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @SuppressLint("MissingPermission")
    private fun dispatchGestureTrigger(source: SosTriggerSource) {
        val container = (application as SosApplication).container
        container.protectionRuntimeCoordinator.onSosTriggered(source)
        vibrateFeedback()

        // 1. Báo trong tiến trình (nếu app đang mở sẽ chuyển thẳng CountdownScreen ngay)
        container.sosRealtimeBus.emit(SosRealtimeEvent.GestureSosTriggered(source))

        // 2. Mở Activity / hiển thị thông báo ưu tiên cao (hỗ trợ cả khi đang khóa màn hình / chạy nền)
        val triggerIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_SOS_COUNTDOWN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TRIGGER_SOURCE, source.name)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            REQ_GESTURE_TRIGGER,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        runCatching { startActivity(triggerIntent) }

        if (container.permissionGate.hasNotificationPermission()) {
            val alertNotification = NotificationCompat.Builder(this, CHANNEL_TRIGGER_ALERT)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("🚨 Đã nhận cử chỉ: ${source.label}")
                .setContentText("Chạm ngay để mở đếm ngược SOS hoặc hủy bằng mã PIN.")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            runCatching {
                NotificationManagerCompat.from(this).notify(TRIGGER_NOTIFICATION_ID, alertNotification)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun vibrateFeedback() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(250L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(250L)
            }
        }
    }

    private fun buildProtectionNotification(settings: ProtectionSettings): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val quickSosIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_SOS_COUNTDOWN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TRIGGER_SOURCE, SosTriggerSource.NOTIFICATION_QUICK_ACTION.name)
        }
        val quickSosPending = PendingIntent.getActivity(
            this,
            REQ_QUICK_SOS,
            quickSosIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, SosProtectionService::class.java).apply {
            action = ACTION_STOP_PROTECTION
        }
        val stopPending = PendingIntent.getService(
            this,
            REQ_STOP_PROTECTION,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val activeFeatures = buildList {
            if (settings.shakeToSosEnabled && accelerometer != null) add("Lắc 3 lần")
            if (settings.quickNotificationSosEnabled) add("Nút SOS nhanh")
            if (settings.powerButtonBestEffortEnabled) add("Nút nguồn (thử nghiệm)")
        }
        val summary = if (activeFeatures.isEmpty()) {
            "Đang trực bảo vệ nền"
        } else {
            "Đang bật: ${activeFeatures.joinToString(" · ")}"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_PROTECTION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SOS Safe · Bảo vệ nền đang bật")
            .setContentText(summary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPending)

        if (settings.quickNotificationSosEnabled) {
            builder.addAction(0, "🚨 Kích hoạt SOS", quickSosPending)
        }
        builder.addAction(0, "Tắt bảo vệ", stopPending)
        return builder.build()
    }

    private fun updateNotification(settings: ProtectionSettings) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildProtectionNotification(settings))
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val protectionChannel = NotificationChannel(
            CHANNEL_PROTECTION,
            "Bảo vệ cử chỉ & Nút SOS nhanh",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Duy trì cảm biến lắc 3 lần và cung cấp nút SOS nhanh trên thanh thông báo."
            setShowBadge(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(protectionChannel)

        val triggerChannel = NotificationChannel(
            CHANNEL_TRIGGER_ALERT,
            "Kích hoạt SOS từ cử chỉ",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Thông báo ưu tiên cao khi phát hiện cử chỉ SOS."
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(triggerChannel)
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            screenToggleReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenToggleReceiver) }
        screenReceiverRegistered = false
        powerButtonDetector.reset()
    }

    private fun unregisterShakeSensor() {
        if (!sensorRegistered) return
        runCatching { sensorManager?.unregisterListener(this) }
        sensorRegistered = false
        shakeDetector.reset()
    }

    private fun cleanupListeners() {
        settingsJob?.cancel()
        settingsJob = null
        unregisterShakeSensor()
        unregisterScreenReceiver()
    }

    override fun onDestroy() {
        cleanupListeners()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_PROTECTION = "sos_background_protection"
        const val CHANNEL_TRIGGER_ALERT = "sos_gesture_trigger_alert"
        const val NOTIFICATION_ID = 4101
        const val TRIGGER_NOTIFICATION_ID = 4102

        const val ACTION_START_PROTECTION = "com.example.sossafe.sensor.ACTION_START_PROTECTION"
        const val ACTION_STOP_PROTECTION = "com.example.sossafe.sensor.ACTION_STOP_PROTECTION"
        const val ACTION_TRIGGER_SOS_COUNTDOWN = "com.example.sossafe.sensor.ACTION_TRIGGER_SOS_COUNTDOWN"
        const val EXTRA_TRIGGER_SOURCE = "extra_trigger_source"

        private const val REQ_OPEN_APP = 301
        private const val REQ_QUICK_SOS = 302
        private const val REQ_STOP_PROTECTION = 303
        private const val REQ_GESTURE_TRIGGER = 304
    }
}
