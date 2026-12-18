package com.example.sossafe.audio

import com.example.sossafe.security.InMemoryAesGcmCryptoBox
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.GeneralSecurityException

class AudioEvidenceEncryptorTest {

    @Test
    fun encryptAndDeleteRaw_protectsAudioAndRemovesUnencryptedTempFile() {
        val tempDir = Files.createTempDirectory("sossafe_audio_test").toFile()
        try {
            val rawFile = File(tempDir, "raw_sample.m4a")
            val encryptedFile = File(tempDir, "aud-1.m4a.enc")
            val sampleAudioBytes = "FAKE_AAC_AUDIO_PAYLOAD_FOR_SD20_TEST_1234567890".toByteArray()
            rawFile.writeBytes(sampleAudioBytes)

            val encryptor = AudioEvidenceEncryptor(InMemoryAesGcmCryptoBox())
            val encryptedSize = encryptor.encryptAndDeleteRaw(rawFile, encryptedFile)

            assertFalse("Tệp âm thanh thô phải bị xóa ngay sau khi mã hóa", rawFile.exists())
            assertTrue(encryptedFile.exists())
            assertTrue(encryptedSize > sampleAudioBytes.size)
            assertFalse(encryptedFile.readBytes().contentEquals(sampleAudioBytes))

            val decrypted = encryptor.decryptFile(encryptedFile)
            assertArrayEquals(sampleAudioBytes, decrypted)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test(expected = GeneralSecurityException::class)
    fun decryptFile_rejectsTamperedCiphertext() {
        val tempDir = Files.createTempDirectory("sossafe_audio_tamper").toFile()
        try {
            val rawFile = File(tempDir, "raw.m4a").apply { writeBytes("SOS_AUDIO_DATA".toByteArray()) }
            val encryptedFile = File(tempDir, "aud-tamper.m4a.enc")

            val encryptor = AudioEvidenceEncryptor(InMemoryAesGcmCryptoBox())
            encryptor.encryptAndDeleteRaw(rawFile, encryptedFile)

            // Cố tình sửa 1 byte trong bản mã → AES-GCM phải từ chối giải mã
            val bytes = encryptedFile.readBytes()
            bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
            encryptedFile.writeBytes(bytes)

            encryptor.decryptFile(encryptedFile)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun inMemoryIndexStore_addsListsAndRemovesRecords() {
        val store = InMemoryAudioEvidenceIndexStore()
        val rec = AudioEvidenceRecord(
            id = "aud-001",
            sosEventId = "sos-100",
            encryptedFileName = "aud-001.m4a.enc",
            createdAtIso = "2026-12-17T10:00:00Z",
            durationSeconds = 42,
            encryptedSizeBytes = 12_345L,
        )
        store.addRecord(rec)
        assertEquals(1, store.listRecords().size)
        assertEquals("aud-001", store.removeRecord("aud-001")?.id)
        assertTrue(store.listRecords().isEmpty())
    }
}
