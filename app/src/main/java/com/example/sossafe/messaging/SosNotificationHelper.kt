package com.example.sossafe.messaging

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.sossafe.MainActivity
import com.example.sossafe.R
import com.example.sossafe.core.contract.PermissionGate

/**
 * Tạo NotificationChannel ưu tiên cao riêng cho cảnh báo SOS và xây dựng PendingIntent (FLAG_IMMUTABLE)
 * mở thẳng màn hình người nhận (`sossafe://receiver/{sosEventId}`) khi bấm thông báo.
 */
class SosNotificationHelper(
    private val context: Context,
    private val permissionGate: PermissionGate,
) {
    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alertChannel = NotificationChannel(
            CHANNEL_SOS_ALERTS,
            "Cảnh báo khẩn cấp SOS",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Thông báo ưu tiên cao khi người thân phát tín hiệu SOS khẩn cấp."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 600)
            setSound(alarmSound, audioAttrs)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        nm.createNotificationChannel(alertChannel)
    }

    @SuppressLint("MissingPermission")
    fun showIncomingSosAlert(
        sosEventId: String,
        senderName: String,
        emergencyLabel: String,
        message: String,
    ) {
        if (!permissionGate.hasNotificationPermission()) return
        ensureChannels()

        val deepLinkUri = Uri.parse("$DEEP_LINK_RECEIVER_PREFIX$sosEventId")
        val intent = Intent(Intent.ACTION_VIEW, deepLinkUri, context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SOS_EVENT_ID, sosEventId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            sosEventId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = buildString {
            append(emergencyLabel)
            if (message.isNotBlank()) {
                append(" · ")
                append(message)
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_SOS_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("🚨 CẢNH BÁO SOS từ $senderName")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\nChạm để xem vị trí và xác nhận hỗ trợ."))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(notificationIdFor(sosEventId), notification)
        }
    }

    @SuppressLint("MissingPermission")
    fun showSosEndedNotice(
        sosEventId: String,
        senderName: String,
    ) {
        if (!permissionGate.hasNotificationPermission()) return
        ensureChannels()

        val deepLinkUri = Uri.parse("$DEEP_LINK_RECEIVER_PREFIX$sosEventId")
        val intent = Intent(Intent.ACTION_VIEW, deepLinkUri, context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SOS_EVENT_ID, sosEventId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (sosEventId + "_ended").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SOS_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("SOS Safe · $senderName đã báo an toàn")
            .setContentText("Sự kiện SOS đã kết thúc. Chạm để xem tóm tắt.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(notificationIdFor(sosEventId), notification)
        }
    }

    private fun notificationIdFor(sosEventId: String): Int =
        NOTIFICATION_ID_BASE + (sosEventId.hashCode() and 0x0FFF)

    companion object {
        const val CHANNEL_SOS_ALERTS = "sos_emergency_alerts"
        const val DEEP_LINK_RECEIVER_PREFIX = "sossafe://receiver/"
        const val EXTRA_SOS_EVENT_ID = "extra_sos_event_id"
        private const val NOTIFICATION_ID_BASE = 5000
    }
}
