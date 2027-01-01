package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncodeSession
import com.ozzkkk.mp3topluindirici.data.convert.Mp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig
import com.ozzkkk.mp3topluindirici.data.convert.PcmChunk
import com.ozzkkk.mp3topluindirici.data.convert.PcmDecoder
import com.ozzkkk.mp3topluindirici.data.convert.PcmFormat
import com.ozzkkk.mp3topluindirici.data.download.AudioFileSaver
import com.ozzkkk.mp3topluindirici.data.download.SavedAudio
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.work.LocalAudioQueueTaskExecutor
import com.ozzkkk.mp3topluindirici.work.LocalConversionTempFileProvider
import com.ozzkkk.mp3topluindirici.work.QueueErrorReason
import com.ozzkkk.mp3topluindirici.work.QueueTaskException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Yerel (`LOCAL_CONVERSION`) dosyaların gerçekten MP3'e dönüştürülmesi. */
class LocalAudioConversionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val permissionPolicy = AudioSourcePermissionPolicy()

    private val settingsProvider: suspend () -> AudioSettings = {
        AudioSettings(
            outputFormat = AudioFormat.MP3,
            quality = AudioQuality.HIGH,
            normalizeVolume = false,
        )
    }

    private class SilentDecoder : PcmDecoder {
        override suspend fun decode(
            source: File,
            onFormat: suspend (PcmFormat) -> Unit,
            onChunk: suspend (PcmChunk) -> Unit,
        ) {
            onFormat(PcmFormat(44_100, 2, 2_000_000))
            repeat(4) { index ->
                val samples = ShortArray(2_048) { 5_000 }
                onChunk(PcmChunk(index * 500_000L, samples, samples.size, 2))
            }
        }
    }

    private class StubEncoder(override val isAvailable: Boolean = true) : Mp3Encoder {
        var openCalls = 0
        var lastBitrate = 0
        override val version: String? = if (isAvailable) "test" else null

        override fun open(config: Mp3EncoderConfig): Mp3EncodeSession {
            openCalls += 1
            lastBitrate = config.bitrateKbps
            return object : Mp3EncodeSession {
                override fun encode(pcm: ShortArray, count: Int, out: ByteArray): Int {
                    val written = minOf(1_200, out.size)
                    for (index in 0 until written) out[index] = 0x33
                    return written
                }

                override fun flush(out: ByteArray): Int = 0
                override fun close() = Unit
            }
        }
    }

    private class FakeSaver : AudioFileSaver {
        var calls = 0
        var savedName: String? = null
        var savedMime: String? = null
        var savedBytes: ByteArray? = null

        override suspend fun save(sourceFile: File, displayName: String, mimeType: String): SavedAudio {
            calls += 1
            savedName = displayName
            savedMime = mimeType
            savedBytes = sourceFile.readBytes()
            return SavedAudio("content://media/audio/$displayName", displayName, sourceFile.length())
        }
    }

    private class FixedTempFiles(private val directory: File) : LocalConversionTempFileProvider {
        val created = mutableListOf<File>()
        override fun createTempFile(suggestedName: String): File =
            File(directory, suggestedName).also { created += it }
    }

    private fun m4aFile(name: String = "kayit.m4a"): File {
        val bytes = ByteArray(3_000) { (it % 211).toByte() }
        "ftyp".toByteArray(Charsets.US_ASCII).copyInto(bytes, 4)
        return tempFolder.newFile(name).apply { writeBytes(bytes) }
    }

    private fun mp3File(name: String = "hazir.mp3"): File {
        val bytes = ByteArray(3_000) { (it % 199).toByte() }
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        return tempFolder.newFile(name).apply { writeBytes(bytes) }
    }

    private fun localItem(source: File, id: String = "yerel-1") = QueueItem(
        id = id,
        title = source.name,
        sourceUrl = source.absolutePath,
        kind = QueueItemKind.LOCAL_CONVERSION,
        createdAtMillis = 1L,
        updatedAtMillis = 1L,
    )

    private fun executor(
        encoder: Mp3Encoder,
        saver: AudioFileSaver,
        tempFiles: LocalConversionTempFileProvider,
    ) = LocalAudioQueueTaskExecutor(
        permissionPolicy = permissionPolicy,
        converter = AudioConversionPipeline(SilentDecoder(), encoder),
        saver = saver,
        settingsProvider = settingsProvider,
        tempFiles = tempFiles,
    )

    @Test
    fun `yerel m4a dosyasi mp3e donusturulup kaydedilir`() = runTest {
        val source = m4aFile()
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val encoder = StubEncoder()
        val progress = mutableListOf<Int>()

        executor(encoder, saver, tempFiles).execute(localItem(source)) { value -> progress += value }

        assertEquals(1, encoder.openCalls)
        assertEquals(320, encoder.lastBitrate) // AudioQuality.HIGH → 320 kbps
        assertEquals(1, saver.calls)
        assertEquals("kayit.mp3", saver.savedName)
        assertEquals("audio/mpeg", saver.savedMime)
        assertEquals("ID3", String(requireNotNull(saver.savedBytes), 0, 3, Charsets.US_ASCII))
        assertEquals(100, progress.last())
        assertTrue(tempFiles.created.all { !it.exists() })
        assertTrue("Kaynak dosya korunmalı", source.exists())
    }

    @Test
    fun `yerel mp3 dosyasi yeniden kodlanmaz`() = runTest {
        val source = mp3File()
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val encoder = StubEncoder()
        val progress = mutableListOf<Int>()

        executor(encoder, saver, tempFiles).execute(localItem(source)) { value -> progress += value }

        assertEquals(0, encoder.openCalls)
        assertEquals("Zaten MP3 olan dosya kopyalanmaz", 0, saver.calls)
        assertEquals(100, progress.last())
        assertEquals(0, tempFiles.created.size)
    }

    @Test
    fun `kodlayici yoksa yerel donusum aciklayici hatayla durur`() = runTest {
        val source = m4aFile()
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(StubEncoder(isAvailable = false), saver, tempFiles).execute(localItem(source)) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(QueueErrorReason.CONVERSION_FAILED, (error as QueueTaskException).reason)
        assertFalse((error as QueueTaskException).retryable)
        assertEquals(0, saver.calls)
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `taninmayan yerel dosya ses olarak kabul edilmez`() = runTest {
        val bogus = tempFolder.newFile("metin.bin").apply {
            writeBytes("bu bir metin dosyasi".toByteArray())
        }
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(StubEncoder(), saver, tempFiles).execute(localItem(bogus)) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(QueueErrorReason.NOT_AN_AUDIO_FILE, (error as QueueTaskException).reason)
        assertEquals(0, saver.calls)
    }

    @Test
    fun `donusum yapilandirilmamissa eski dogrulama davranisi korunur`() = runTest {
        val source = mp3File("dogrula.mp3")
        val progress = mutableListOf<Int>()

        // converter verilmedi → 5. aşama davranışı: yalnızca oku ve doğrula.
        LocalAudioQueueTaskExecutor(permissionPolicy).execute(localItem(source)) { value ->
            progress += value
        }

        assertEquals(100, progress.last())
        assertTrue(progress.isNotEmpty())
    }
}
