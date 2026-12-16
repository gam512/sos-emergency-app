package com.example.sossafe.core.contract

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Hợp đồng hàng đợi offline cho các thao tác SOS quan trọng.
 *
 * - **Người triển khai chính**: Vũ Bảo (Room + WorkManager với constraint `NetworkType.CONNECTED`).
 * - **Người tiêu dùng**: Thanh Hải (`SosRepository`, `SosLocationService`, `SosFirebaseMessagingService`, `SmsStatusReceiver`).
 *
 * ### Hợp đồng hành vi bắt buộc
 * 1. **Thread-safety**: Mọi hàm `suspend` phải an toàn khi gọi đồng thời từ nhiều coroutine/dispatcher
 *    (UI, Foreground Service, BroadcastReceiver, FCM Service).
 * 2. **Idempotency**: Khóa duy nhất theo `idempotencyKey`. Nếu enqueue lại cùng `idempotencyKey`,
 *    bỏ qua hoặc cập nhật bản ghi thay vì chèn trùng.
 * 3. **Thứ tự đồng bộ (Ordering)**:
 *    - `PendingSosCreate` PHẢI được sync thành công trước mọi `PendingLocationBatch`, `PendingDeliveryReport`,
 *      và `PendingSosEnd` tham chiếu cùng `localEventId`.
 *    - Khi server trả `serverEventId`, worker phải ánh xạ `localEventId -> serverEventId` cho các bản ghi phụ thuộc.
 *    - `PendingLocationBatch` giữ nguyên thứ tự FIFO theo `enqueuedAtIso`.
 *    - `PendingFcmTokenSync` chỉ cần giữ token mới nhất cho mỗi `deviceId`.
 * 4. **Độ bền**: Triển khai thật bằng Room phải lưu xuống đĩa trước khi hàm `enqueue*` trả về.
 */
interface SosOutbox {
    suspend fun enqueueSosCreate(item: PendingSosCreate): String
    suspend fun enqueueSosEnd(item: PendingSosEnd)
    suspend fun enqueueLocationBatch(item: PendingLocationBatch)
    suspend fun enqueueAck(item: PendingAck)
    suspend fun enqueueDeliveryReport(item: PendingDeliveryReport)
    suspend fun enqueueFcmTokenSync(item: PendingFcmTokenSync)

    fun observePendingCount(): Flow<Int>
    fun observeSnapshot(): StateFlow<OutboxSnapshot>

    /** Gợi ý WorkManager chạy đồng bộ sớm khi phát hiện có mạng trở lại. */
    fun triggerSyncNow()
}

/**
 * Bản cài đặt in-memory tạm thời (KHÔNG lưu đĩa) để Thanh Hải phát triển và viết unit test độc lập
 * trong lúc chờ Vũ Bảo hoàn thiện Room + WorkManager.
 */
class InMemorySosOutbox : SosOutbox {
    private val mutex = Mutex()
    private val _snapshot = MutableStateFlow(OutboxSnapshot())

    override suspend fun enqueueSosCreate(item: PendingSosCreate): String = mutex.withLock {
        val current = _snapshot.value
        val exists = current.pendingCreates.any { it.idempotencyKey == item.idempotencyKey }
        if (!exists) {
            _snapshot.value = current.copy(pendingCreates = current.pendingCreates + item)
        }
        item.localEventId
    }

    override suspend fun enqueueSosEnd(item: PendingSosEnd) = mutex.withLock {
        val current = _snapshot.value
        val exists = current.pendingEnds.any { it.idempotencyKey == item.idempotencyKey }
        if (!exists) {
            _snapshot.value = current.copy(pendingEnds = current.pendingEnds + item)
        }
    }

    override suspend fun enqueueLocationBatch(item: PendingLocationBatch) = mutex.withLock {
        val current = _snapshot.value
        val exists = current.pendingLocationBatches.any { it.idempotencyKey == item.idempotencyKey }
        if (!exists) {
            _snapshot.value = current.copy(
                pendingLocationBatches = current.pendingLocationBatches + item,
            )
        }
    }

    override suspend fun enqueueAck(item: PendingAck) = mutex.withLock {
        val current = _snapshot.value
        val exists = current.pendingAcks.any { it.idempotencyKey == item.idempotencyKey }
        if (!exists) {
            _snapshot.value = current.copy(pendingAcks = current.pendingAcks + item)
        }
    }

    override suspend fun enqueueDeliveryReport(item: PendingDeliveryReport) = mutex.withLock {
        val current = _snapshot.value
        val exists = current.pendingDeliveryReports.any { it.idempotencyKey == item.idempotencyKey }
        if (!exists) {
            _snapshot.value = current.copy(
                pendingDeliveryReports = current.pendingDeliveryReports + item,
            )
        }
    }

    override suspend fun enqueueFcmTokenSync(item: PendingFcmTokenSync) = mutex.withLock {
        val current = _snapshot.value
        val filtered = current.pendingFcmTokens.filterNot { it.deviceId == item.deviceId }
        _snapshot.value = current.copy(pendingFcmTokens = filtered + item)
    }

    override fun observePendingCount(): Flow<Int> = _snapshot.map { it.totalPendingCount }

    override fun observeSnapshot(): StateFlow<OutboxSnapshot> = _snapshot.asStateFlow()

    override fun triggerSyncNow() {
        // No-op ở bản in-memory; Vũ Bảo sẽ nối WorkManager.enqueueUniqueWork(...) ở bản thật.
    }

    /** Hỗ trợ unit test dọn trạng thái giữa các test case. */
    suspend fun clear() = mutex.withLock {
        _snapshot.value = OutboxSnapshot()
    }
}
