package com.example.sossafe.audio

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.sossafe.core.contract.PermissionGate
import com.example.sossafe.security.ProtectionSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class AudioEvidenceUiState(
    val isRecording: Boolean = false,
    val activeEventId: String? = null,
    val elapsedSeconds: Int = 0,
    val lastNotice: String? = null,
    val records: List<AudioEvidenceRecord> = emptyList(),
)

/**
 * Điều phối ghi âm bằng chứng trong phiên SOS (SD20):
 * - Chỉ ghi âm khi người dùng đã bật tính năng, đã xác nhận đồng ý VÀ đã cấp quyền `RECORD_AUDIO`.
 * - Nếu bị từ chối quyền Micro: bỏ qua ghi âm an toàn, ghi nhận thông báo minh bạch, không làm gián đoạn SOS.
 */
class AudioEvidenceCoordinator(
    private val appContext: Context,
    private val permissionGate: PermissionGate,
    private val settingsStore: ProtectionSettingsStore,
    private val indexStore: AudioEvidenceIndexStore,
    private val evidenceDir: File = File(appContext.filesDir, "evidence"),
) {
    private val _state = MutableStateFlow(
        AudioEvidenceUiState(records = indexStore.listRecords()),
    )
    val state: StateFlow<AudioEvidenceUiState> = _state.asStateFlow()

    fun getEvidenceDirectory(): File = evidenceDir.apply { mkdirs() }

    /**
     * Bắt đầu ghi âm cho phiên SOS nếu đủ điều kiện quyền và đồng ý.
     * Trả về `true` nếu đã yêu cầu khởi chạy dịch vụ ghi âm.
     */
    fun startRecordingForSosIfPermitted(sosEventId: String, isTestMode: Boolean): Boolean {
        if (isTestMode) {
            _state.update {
                it.copy(lastNotice = "Chế độ thử nghiệm — không ghi âm thật.")
            }
            return false
        }

        val settings = settingsStore.settings.value
        if (!settings.recordAudioEnabled || !settings.audioConsentGranted) {
            return false
        }

        if (!permissionGate.hasRecordAudioPermission()) {
            _state.update {
                it.copy(
                    isRecording = false,
                    lastNotice = "Chưa có quyền Micro — đã bỏ qua ghi âm, vẫn tiếp tục gửi SOS.",
                )
            }
            return false
        }

        val intent = Intent(appContext, SosAudioEvidenceService::class.java).apply {
            action = SosAudioEvidenceService.ACTION_START_RECORDING
            putExtra(SosAudioEvidenceService.EXTRA_SOS_EVENT_ID, sosEventId)
        }
        return try {
            ContextCompat.startForegroundService(appContext, intent)
            _state.update { it.copy(lastNotice = null) }
            true
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isRecording = false,
                    lastNotice = "Không thể khởi chạy ghi âm nền (${e.localizedMessage ?: "hạn chế hệ thống"}), SOS vẫn tiếp tục.",
                )
            }
            false
        }
    }

    fun stopRecording() {
        val intent = Intent(appContext, SosAudioEvidenceService::class.java).apply {
            action = SosAudioEvidenceService.ACTION_STOP_RECORDING
        }
        runCatching { appContext.startService(intent) }
        if (!_state.value.isRecording) return
        _state.update { it.copy(isRecording = false, activeEventId = null, elapsedSeconds = 0) }
    }

    fun deleteEvidence(recordId: String) {
        val removed = indexStore.removeRecord(recordId) ?: return
        val targetFile = File(getEvidenceDirectory(), removed.encryptedFileName)
        runCatching { targetFile.delete() }
        _state.update {
            it.copy(
                records = indexStore.listRecords(),
                lastNotice = "Đã xóa bản ghi bằng chứng.",
            )
        }
    }

    internal fun onRecordingStarted(eventId: String) {
        _state.update {
            it.copy(
                isRecording = true,
                activeEventId = eventId,
                elapsedSeconds = 0,
                lastNotice = "Đang ghi âm bằng chứng (có thông báo công khai & mã hóa Keystore).",
            )
        }
    }

    internal fun onRecordingTick(elapsedSeconds: Int) {
        _state.update { it.copy(elapsedSeconds = elapsedSeconds) }
    }

    internal fun onRecordingSaved(record: AudioEvidenceRecord) {
        indexStore.addRecord(record)
        _state.update {
            it.copy(
                isRecording = false,
                activeEventId = null,
                elapsedSeconds = 0,
                records = indexStore.listRecords(),
                lastNotice = "Đã lưu tệp ghi âm mã hóa (${record.durationSeconds}s).",
            )
        }
    }

    internal fun onRecordingStoppedWithNotice(notice: String) {
        _state.update {
            it.copy(
                isRecording = false,
                activeEventId = null,
                elapsedSeconds = 0,
                lastNotice = notice,
            )
        }
    }
}
