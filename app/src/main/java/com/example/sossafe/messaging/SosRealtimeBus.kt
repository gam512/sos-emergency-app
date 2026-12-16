package com.example.sossafe.messaging

import com.example.sossafe.DeliveryStatus
import com.example.sossafe.core.contract.DeliveryReportChannel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface SosRealtimeEvent {
    /** Cập nhật cục bộ ngay lập tức từ SmsStatusReceiver (SENT / DELIVERED / FAILED). */
    data class RecipientStatusUpdated(
        val sosEventId: String,
        val recipientId: String,
        val status: DeliveryStatus,
        val channel: DeliveryReportChannel,
    ) : SosRealtimeEvent

    /** Tín hiệu từ FCM data message (SOS_STATUS_UPDATED hoặc SOS_ENDED) yêu cầu làm mới GET /sos/{id}. */
    data class RemoteRefreshRequested(
        val sosEventId: String,
        val eventType: String,
    ) : SosRealtimeEvent

    /** Deep link mở màn hình người nhận khi MainActivity nhận onNewIntent (singleTop). */
    data class OpenReceiverEvent(
        val sosEventId: String,
    ) : SosRealtimeEvent
}

/**
 * Kênh sự kiện nhẹ trong tiến trình kết nối FCM Service, SmsStatusReceiver và MainActivity với ViewModel/UI.
 */
class SosRealtimeBus {
    private val _events = MutableSharedFlow<SosRealtimeEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SosRealtimeEvent> = _events.asSharedFlow()

    fun emit(event: SosRealtimeEvent) {
        _events.tryEmit(event)
    }
}
