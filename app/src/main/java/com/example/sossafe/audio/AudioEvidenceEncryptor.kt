package com.example.sossafe.audio

import android.content.Context
import com.example.sossafe.security.CryptoBox
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AudioEvidenceRecord(
    val id: String,
    val sosEventId: String,
    val encryptedFileName: String,
    val createdAtIso: String,
    val durationSeconds: Int,
    val encryptedSizeBytes: Long,
    val isEncrypted: Boolean = true,
)

/**
 * Mã hóa tệp ghi âm bằng chứng bằng AES-256-GCM (khóa bảo vệ trong Android Keystore)
 * và xóa ngay tệp âm thanh thô tạm thời sau khi mã hóa xong (SD20).
 */
class AudioEvidenceEncryptor(
    private val cryptoBox: CryptoBox,
) {
    fun encryptAndDeleteRaw(rawFile: File, encryptedOutputFile: File): Long {
        require(rawFile.exists() && rawFile.isFile) { "Raw audio file does not exist" }
        val rawBytes = rawFile.readBytes()
        val encrypted = cryptoBox.encrypt(rawBytes)
        encryptedOutputFile.parentFile?.mkdirs()
        encryptedOutputFile.writeBytes(encrypted)
        // Xóa dữ liệu thô khỏi bộ nhớ và xóa tệp tạm chưa mã hóa
        rawBytes.fill(0)
        runCatching { rawFile.delete() }
        return encrypted.size.toLong()
    }

    fun decryptFile(encryptedFile: File): ByteArray {
        require(encryptedFile.exists() && encryptedFile.isFile) { "Encrypted audio file does not exist" }
        return cryptoBox.decrypt(encryptedFile.readBytes())
    }
}

interface AudioEvidenceIndexStore {
    fun listRecords(): List<AudioEvidenceRecord>
    fun addRecord(record: AudioEvidenceRecord)
    fun removeRecord(id: String): AudioEvidenceRecord?
}

class SharedPrefsAudioEvidenceIndexStore(
    context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true },
    prefsName: String = "sossafe_audio_evidence_index",
) : AudioEvidenceIndexStore {

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun listRecords(): List<AudioEvidenceRecord> {
        val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<AudioEvidenceRecord>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.createdAtIso }
    }

    override fun addRecord(record: AudioEvidenceRecord) {
        val updated = (listOf(record) + listRecords().filterNot { it.id == record.id })
            .take(MAX_STORED_RECORDS)
        save(updated)
    }

    override fun removeRecord(id: String): AudioEvidenceRecord? {
        val current = listRecords()
        val target = current.firstOrNull { it.id == id } ?: return null
        save(current.filterNot { it.id == id })
        return target
    }

    private fun save(records: List<AudioEvidenceRecord>) {
        prefs.edit().putString(KEY_RECORDS, json.encodeToString(records)).apply()
    }

    companion object {
        private const val KEY_RECORDS = "records_v1"
        private const val MAX_STORED_RECORDS = 20
    }
}

class InMemoryAudioEvidenceIndexStore : AudioEvidenceIndexStore {
    private val records = mutableListOf<AudioEvidenceRecord>()

    override fun listRecords(): List<AudioEvidenceRecord> = records.toList()

    override fun addRecord(record: AudioEvidenceRecord) {
        records.removeAll { it.id == record.id }
        records.add(0, record)
    }

    override fun removeRecord(id: String): AudioEvidenceRecord? {
        val target = records.firstOrNull { it.id == id } ?: return null
        records.removeAll { it.id == id }
        return target
    }
}
