package com.example.sossafe.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.sossafe.MainActivity
import com.example.sossafe.R
import com.example.sossafe.SosApplication
import com.example.sossafe.sos.formatUtcIsoNow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Foreground Service (`foregroundServiceType="microphone"`) ghi âm bằng chứng trong phiên SOS (SD20).
 *
 * Nguyên tắc minh bạch & an toàn:
 * - Chỉ khởi chạy khi người dùng đã cấp quyền `RECORD_AUDIO` và bật đồng ý ghi âm.
 * - Luôn hiển thị thông báo cố định rõ ràng kèm nút **"Dừng ghi âm"**.
 * - Giới hạn thời lượng tối đa ([MAX_DURATION_SECONDS]) để bảo vệ bộ nhớ và pin.
 * - Mã hóa ngay tệp âm thanh bằng AES-256-GCM (Android Keystore) và xóa tệp thô tạm thời.
 */
class SosAudioEvidenceService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null

    private var mediaRecorder: MediaRecorder? = null
    private var activeEventId: String? = null
    private var rawTempFile: File? = null
    private var startedAtMs: Long = 0L
    private var isFinishing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as SosApplication).container
        val coordinator = container.audioEvidenceCoordinator

        when (intent?.action) {
            ACTION_STOP_RECORDING -> {
                finishRecordingAndStop("Đã dừng ghi âm bằng chứng.")
                return START_NOT_STICKY
            }

            ACTION_START_RECORDING, null -> {
                if (!container.permissionGate.hasRecordAudioPermission()) {
                    coordinator.onRecordingStoppedWithNotice(
                        "Không có quyền Micro — bỏ qua ghi âm, vẫn tiếp tục SOS.",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (mediaRecorder != null) {
                    return START_NOT_STICKY
                }

                val eventId = intent?.getStringExtra(EXTRA_SOS_EVENT_ID) ?: "sos-local"
                activeEventId = eventId
                isFinishing = false

                try {
                    val notification = buildNotification("Đang ghi âm môi trường (mã hóa AES-GCM)")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (e: Exception) {
                    coordinator.onRecordingStoppedWithNotice(
                        "Hệ thống từ chối chạy dịch vụ Micro: ${e.localizedMessage ?: "lỗi quyền"}.",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                val tempFile = File(cacheDir, "sos_raw_${UUID.randomUUID()}.m4a")
                rawTempFile = tempFile

                val started = startMediaRecorder(tempFile)
                if (!started) {
                    runCatching { tempFile.delete() }
                    rawTempFile = null
                    coordinator.onRecordingStoppedWithNotice(
                        "Không thể mở Micro để ghi âm — SOS vẫn tiếp tục bình thường.",
                    )
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }

                startedAtMs = System.currentTimeMillis()
                coordinator.onRecordingStarted(eventId)
                startDurationTimer()
                return START_NOT_STICKY
            }

            else -> return START_NOT_STICKY
        }
    }

    private fun startMediaRecorder(outputFile: File): Boolean {
        return try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16_000)
                setAudioEncodingBitRate(64_000)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            true
        } catch (_: Exception) {
            releaseRecorderQuietly()
            false
        }
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        val container = (application as SosApplication).container
        timerJob = serviceScope.launch {
            while (isActive && mediaRecorder != null) {
                val elapsed = ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(0)
                container.audioEvidenceCoordinator.onRecordingTick(elapsed)
                updateNotification("Đang ghi âm bằng chứng · ${formatDuration(elapsed)} (mã hóa)")
                if (elapsed >= MAX_DURATION_SECONDS) {
                    finishRecordingAndStop("Đã đạt giới hạn thời lượng ghi âm (${MAX_DURATION_SECONDS / 60} phút).")
                    break
                }
                delay(1000L)
            }
        }
    }

    private fun finishRecordingAndStop(fallbackNotice: String) {
        if (isFinishing) return
        isFinishing = true
        timerJob?.cancel()
        timerJob = null

        val recorder = mediaRecorder
        mediaRecorder = null
        val tempFile = rawTempFile
        rawTempFile = null
        val eventId = activeEventId ?: "sos-local"
        val durationSec = if (startedAtMs > 0L) {
            ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(1)
        } else {
            0
        }

        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }

        val container = (application as SosApplication).container
        if (tempFile != null && tempFile.exists() && tempFile.length() > 0L) {
            serviceScope.launch {
                val savedRecord = withContext(Dispatchers.IO) {
                    runCatching {
                        val recordId = "aud-${UUID.randomUUID().toString().take(8)}"
                        val encryptedName = "$recordId.m4a.enc"
                        val destFile = File(container.audioEvidenceCoordinator.getEvidenceDirectory(), encryptedName)
                        val encryptedSize = container.audioEvidenceEncryptor.encryptAndDeleteRaw(tempFile, destFile)
                        AudioEvidenceRecord(
                            id = recordId,
                            sosEventId = eventId,
                            encryptedFileName = encryptedName,
                            createdAtIso = formatUtcIsoNow(),
                            durationSeconds = durationSec,
                            encryptedSizeBytes = encryptedSize,
                            isEncrypted = true,
                        )
                    }.getOrElse {
                        runCatching { tempFile.delete() }
                        null
                    }
                }
                if (savedRecord != null) {
                    container.audioEvidenceCoordinator.onRecordingSaved(savedRecord)
                } else {
                    container.audioEvidenceCoordinator.onRecordingStoppedWithNotice(
                        "Không thể mã hóa tệp ghi âm; tệp tạm đã được xóa an toàn.",
                    )
                }
                ServiceCompat.stopForeground(this@SosAudioEvidenceService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        } else {
            runCatching { tempFile?.delete() }
            container.audioEvidenceCoordinator.onRecordingStoppedWithNotice(fallbackNotice)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun releaseRecorderQuietly() {
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, SosAudioEvidenceService::class.java).apply {
            action = ACTION_STOP_RECORDING
        }
        val stopPending = PendingIntent.getService(
            this,
            REQ_STOP_AUDIO,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SOS Safe · Đang ghi âm bằng chứng")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPending)
            .addAction(0, "Dừng ghi âm", stopPending)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ghi âm bằng chứng SOS",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Hiển thị rõ ràng khi ứng dụng đang ghi âm bằng chứng trong phiên SOS."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun formatDuration(totalSec: Int): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return "%02d:%02d".format(m, s)
    }

    override fun onDestroy() {
        timerJob?.cancel()
        releaseRecorderQuietly()
        rawTempFile?.let { runCatching { it.delete() } }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "sos_audio_evidence"
        const val NOTIFICATION_ID = 4201
        const val MAX_DURATION_SECONDS = 300

        const val ACTION_START_RECORDING = "com.example.sossafe.audio.ACTION_START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.example.sossafe.audio.ACTION_STOP_RECORDING"
        const val EXTRA_SOS_EVENT_ID = "extra_sos_event_id"

        private const val REQ_OPEN_APP = 401
        private const val REQ_STOP_AUDIO = 402
    }
}
