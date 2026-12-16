package com.example.sossafe

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.sossafe.messaging.SosNotificationHelper
import com.example.sossafe.messaging.SosRealtimeEvent
import com.example.sossafe.ui.theme.SosSafeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as SosApplication).container
        container.sosNotificationHelper.ensureChannels()

        val initialReceiverEventId = extractReceiverEventId(intent)

        // Giao diện sáng cố định, thanh trạng thái trong suốt với biểu tượng tối
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        setContent {
            SosSafeTheme {
                SosSafeApp(initialReceiverEventId = initialReceiverEventId)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val eventId = extractReceiverEventId(intent) ?: return
        val container = (application as SosApplication).container
        container.sosRealtimeBus.emit(SosRealtimeEvent.OpenReceiverEvent(eventId))
    }

    private fun extractReceiverEventId(intent: Intent?): String? {
        if (intent == null) return null
        val fromExtra = intent.getStringExtra(SosNotificationHelper.EXTRA_SOS_EVENT_ID)
        if (!fromExtra.isNullOrBlank()) return fromExtra

        val data = intent.data ?: return null
        return when {
            data.scheme == "sossafe" && data.host == "receiver" -> {
                data.lastPathSegment?.takeIf { it.isNotBlank() }
            }
            data.scheme == "https" && data.host == "sossafe.app" -> {
                val segments = data.pathSegments
                if (segments.size >= 2 && segments[0] == "sos") {
                    segments[1].takeIf { it.isNotBlank() }
                } else {
                    null
                }
            }
            else -> null
        }
    }
}
