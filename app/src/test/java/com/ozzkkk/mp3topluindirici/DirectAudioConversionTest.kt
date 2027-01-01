package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionErrorKind
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncodeSession
import com.ozzkkk.mp3topluindirici.data.convert.Mp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig
import com.ozzkkk.mp3topluindirici.data.convert.PcmChunk
import com.ozzkkk.mp3topluindirici.data.convert.PcmDecoder
import com.ozzkkk.mp3topluindirici.data.convert.PcmFormat
import com.ozzkkk.mp3topluindirici.data.download.AudioDownloader
import com.ozzkkk.mp3topluindirici.data.download.AudioFileSaver
import com.ozzkkk.mp3topluindirici.data.download.DownloadProgress
import com.ozzkkk.mp3topluindirici.data.download.DownloadResult
import com.ozzkkk.mp3topluindirici.data.download.SavedAudio
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.work.DirectAudioDownloadTaskExecutor
import com.ozzkkk.mp3topluindirici.work.DownloadTempFileProvider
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

/**
 * İndirme → MP3 dönüştürme → MediaStore kaydı akışı.
 *
 * Dönüştürme hattı gerçek (pipeline), ancak çözücü/kodlayıcı taklittir: cihaz kodekleri ve native
 * LAME JVM'de bulunmaz.
 */
class DirectAudioConversionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val permissionPolicy = AudioSourcePermissionPolicy()

    private val settingsProvider: suspend () -> AudioSettings = {
        AudioSettings(
            outputFormat = AudioFormat.MP3,
            quality = AudioQuality.MEDIUM,
            normalizeVolume = false,
        )
    }

    private class FakeDownloader(
        private val content: () -> ByteArray,
    ) : AudioDownloader {
        var calls = 0
        override suspend fun download(
            url: String,
            targetFile: File,
            onProgress: suspend (DownloadProgress) -> Unit,
        ): DownloadResult {
            calls += 1
            onProgress(DownloadProgress(0, 100))
            targetFile.writeBytes(content())
            onProgress(DownloadProgress(50, 100))
            onProgress(DownloadProgress(100, 100))
            return DownloadResult(targetFile, targetFile.length(), "audio/mp4", false)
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

    private class FixedTempFiles(private val directory: File) : DownloadTempFileProvider {
        val created = mutableListOf<File>()
        override fun createTempFile(suggestedName: String): File =
            File(directory, suggestedName).also { created += it }
    }

    private class SilentDecoder : PcmDecoder {
        override suspend fun decode(
            source: File,
            onFormat: suspend (PcmFormat) -> Unit,
            onChunk: suspend (PcmChunk) -> Unit,
        ) {
            onFormat(PcmFormat(44_100, 2, 1_000_000))
            repeat(4) { index ->
                val samples = ShortArray(2_048) { 4_000 }
                onChunk(PcmChunk(index * 250_000L, samples, samples.size, 2))
            }
        }
    }

    private class StubEncoder(override val isAvailable: Boolean = true) : Mp3Encoder {
        var openCalls = 0
        override val version: String? = if (isAvailable) "test" else null

        override fun open(config: Mp3EncoderConfig): Mp3EncodeSession {
            openCalls += 1
            return object : Mp3EncodeSession {
                override fun encode(pcm: ShortArray, count: Int, out: ByteArray): Int {
                    val written = minOf(1_500, out.size)
                    for (index in 0 until written) out[index] = 0x44
                    return written
                }

                override fun flush(out: ByteArray): Int {
                    val written = minOf(128, out.size)
                    for (index in 0 until written) out[index] = 0x44
                    return written
                }

                override fun close() = Unit
            }
        }
    }

    private fun m4aBytes(size: Int = 3_000): ByteArray {
        val bytes = ByteArray(size) { (it % 233).toByte() }
        "ftyp".toByteArray(Charsets.US_ASCII).copyInto(bytes, 4)
        return bytes
    }

    private fun mp3Bytes(size: Int = 3_000): ByteArray {
        val bytes = ByteArray(size) { (it % 227).toByte() }
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        return bytes
    }

    private fun directItem(url: String, title: String) = QueueItem(
        id = "indirme-${title.hashCode()}",
        title = title,
        sourceUrl = url,
        kind = QueueItemKind.DIRECT_AUDIO,
        createdAtMillis = 1L,
        updatedAtMillis = 1L,
    )

    private fun executor(
        downloader: AudioDownloader,
        saver: AudioFileSaver,
        tempFiles: DownloadTempFileProvider,
        encoder: Mp3Encoder = StubEncoder(),
    ) = DirectAudioDownloadTaskExecutor(
        permissionPolicy = permissionPolicy,
        downloader = downloader,
        saver = saver,
        tempFiles = tempFiles,
        converter = AudioConversionPipeline(SilentDecoder(), encoder),
        settingsProvider = settingsProvider,
    )

    @Test
    fun `m4a baglantisi mp3e donusturulerek kaydedilir`() = runTest {
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val progress = mutableListOf<Int>()

        executor(FakeDownloader { m4aBytes() }, saver, tempFiles)
            .execute(directItem("https://ornek.com/muzik/parca.m4a", "parca.m4a")) { value ->
                progress += value
            }

        assertEquals(1, saver.calls)
        assertEquals("parca.mp3", saver.savedName)
        assertEquals("audio/mpeg", saver.savedMime)
        val saved = requireNotNull(saver.savedBytes)
        assertEquals("ID3", String(saved, 0, 3, Charsets.US_ASCII))
        assertTrue("Ses verisi yazılmalı", saved.size > 1_000)

        assertEquals("İlerleme 100 ile bitmeli", 100, progress.last())
        assertEquals("İlerleme tek yönlü artmalı", progress.sorted(), progress)
        // Hem indirme hem dönüştürme geçici dosyaları silinir.
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `mp3 baglantisi yeniden kodlanmaz`() = runTest {
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val encoder = StubEncoder()

        executor(FakeDownloader { mp3Bytes() }, saver, tempFiles, encoder)
            .execute(directItem("https://ornek.com/muzik/parca.mp3", "parca.mp3")) {}

        assertEquals(1, saver.calls)
        assertEquals(0, encoder.openCalls)
        assertEquals("parca.mp3", saver.savedName)
        assertEquals("audio/mpeg", saver.savedMime)
    }

    @Test
    fun `kodlayici yoksa donusum hatasi bildirilir ve dosya kaydedilmez`() = runTest {
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(
                downloader = FakeDownloader { m4aBytes() },
                saver = saver,
                tempFiles = tempFiles,
                encoder = StubEncoder(isAvailable = false),
            ).execute(directItem("https://ornek.com/muzik/parca.m4a", "parca.m4a")) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(QueueErrorReason.CONVERSION_FAILED, (error as QueueTaskException).reason)
        assertFalse("Dönüştürme hatası kalıcıdır", error.retryable)
        assertEquals(0, saver.calls)
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `cikis bicimi mp3 degilse dosya ozgun biciminde kaydedilir`() = runTest {
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val encoder = StubEncoder()
        val executorWithOggSettings = DirectAudioDownloadTaskExecutor(
            permissionPolicy = permissionPolicy,
            downloader = FakeDownloader { m4aBytes() },
            saver = saver,
            tempFiles = tempFiles,
            converter = AudioConversionPipeline(SilentDecoder(), encoder),
            settingsProvider = { AudioSettings(outputFormat = AudioFormat.M4A) },
        )

        executorWithOggSettings.execute(directItem("https://ornek.com/muzik/parca.m4a", "parca.m4a")) {}

        assertEquals(0, encoder.openCalls)
        assertEquals("audio/mp4", saver.savedMime)
        assertEquals("parca.m4a", saver.savedName)
    }

    @Test
    fun `donusturme hatasi turu kullaniciya aciklanir`() {
        val error = com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException(
            message = "Dosyada ses izi bulunamadı.",
            kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
        )
        assertTrue(error.message!!.contains("ses izi"))
    }
}
