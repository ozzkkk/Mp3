package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.AudioDownloadException
import com.ozzkkk.mp3topluindirici.data.download.AudioDownloader
import com.ozzkkk.mp3topluindirici.data.download.AudioFileSaver
import com.ozzkkk.mp3topluindirici.data.download.DownloadProgress
import com.ozzkkk.mp3topluindirici.data.download.DownloadResult
import com.ozzkkk.mp3topluindirici.data.download.SavedAudio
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** İzinli doğrudan ses indirmesi: indirme → içerik doğrulama → MediaStore kaydı akışı. */
class DirectAudioDownloadTaskExecutorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val permissionPolicy = AudioSourcePermissionPolicy()

    private class FakeDownloader(
        private val content: () -> ByteArray,
        private val failWith: AudioDownloadException? = null,
        private val partialWriteBeforeFail: Boolean = false,
    ) : AudioDownloader {
        var calls = 0
        var lastUrl: String? = null

        override suspend fun download(
            url: String,
            targetFile: File,
            onProgress: suspend (DownloadProgress) -> Unit,
        ): DownloadResult {
            calls += 1
            lastUrl = url
            failWith?.let { failure ->
                if (partialWriteBeforeFail) {
                    targetFile.writeBytes(content().copyOfRange(0, 100))
                }
                throw failure
            }
            onProgress(DownloadProgress(0, 100))
            onProgress(DownloadProgress(60, 100))
            targetFile.writeBytes(content())
            onProgress(DownloadProgress(100, 100))
            return DownloadResult(targetFile, targetFile.length(), "audio/mpeg", false)
        }
    }

    private class FakeSaver : AudioFileSaver {
        var savedName: String? = null
        var savedMime: String? = null
        var savedSize: Long = 0
        var calls = 0

        override suspend fun save(sourceFile: File, displayName: String, mimeType: String): SavedAudio {
            calls += 1
            assertTrue("Kayıt anında geçici dosya mevcut olmalı", sourceFile.isFile)
            savedName = displayName
            savedMime = mimeType
            savedSize = sourceFile.length()
            return SavedAudio("content://media/audio/$displayName", displayName, sourceFile.length())
        }
    }

    private class FixedTempFiles(private val directory: File) : DownloadTempFileProvider {
        val created = mutableListOf<File>()
        override fun createTempFile(suggestedName: String): File =
            File(directory, suggestedName).also { created += it }
    }

    private fun mp3Bytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        for (index in 3 until size) bytes[index] = (index % 251).toByte()
        return bytes
    }

    private fun directItem(url: String = "https://ornek.com/muzik/parca.mp3") = QueueItem(
        id = "indirme-1",
        title = "parca.mp3",
        sourceUrl = url,
        kind = QueueItemKind.DIRECT_AUDIO,
        updatedAtMillis = System.currentTimeMillis(),
        createdAtMillis = System.currentTimeMillis(),
    )

    private fun executor(
        downloader: AudioDownloader,
        saver: AudioFileSaver,
        tempFiles: DownloadTempFileProvider,
    ) = DirectAudioDownloadTaskExecutor(
        permissionPolicy = permissionPolicy,
        downloader = downloader,
        saver = saver,
        tempFiles = tempFiles,
    )

    @Test
    fun `izinli ses bagi indirilir kaydedilir ve ilerleme yuzde olarak bildirilir`() = runTest {
        val downloader = FakeDownloader({ mp3Bytes(8_000) })
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val progressValues = mutableListOf<Int>()

        executor(downloader, saver, tempFiles).execute(directItem()) { progress ->
            progressValues += progress
        }

        assertEquals(1, downloader.calls)
        assertEquals("https://ornek.com/muzik/parca.mp3", downloader.lastUrl)
        assertEquals(1, saver.calls)
        assertEquals("parca.mp3", saver.savedName)
        assertEquals("audio/mpeg", saver.savedMime)
        assertEquals(8_000L, saver.savedSize)
        assertEquals(100, progressValues.last())
        // Geçici indirme dosyası iş sonunda silinir; kullanıcıya yalnızca MediaStore kopyası kalır.
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `youtube bagi indirilmez`() = runTest {
        val downloader = FakeDownloader({ mp3Bytes(8_000) })
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(downloader, saver, tempFiles)
                .execute(directItem("https://www.youtube.com/watch?v=abcdefghijk")) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(QueueErrorReason.PERMISSION_DENIED, (error as QueueTaskException).reason)
        assertFalse(error.retryable)
        assertEquals(0, downloader.calls)
        assertEquals(0, saver.calls)
    }

    @Test
    fun `ses olmayan icerik kaydedilmez`() = runTest {
        val downloader = FakeDownloader(content = { "bu bir metin".toByteArray() })
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(downloader, saver, tempFiles).execute(directItem()) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(QueueErrorReason.NOT_AN_AUDIO_FILE, (error as QueueTaskException).reason)
        assertEquals(0, saver.calls)
        assertNull(saver.savedName)
    }

    @Test
    fun `gecici ag hatasi yeniden denenebilir olarak isaretlenir`() = runTest {
        val downloader = FakeDownloader(
            content = { mp3Bytes(8_000) },
            failWith = AudioDownloadException("İndirme kesildi", retryable = true),
        )
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(downloader, saver, tempFiles).execute(directItem()) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertTrue((error as QueueTaskException).retryable)
        assertEquals(0, saver.calls)
    }

    @Test
    fun `gecici hatadan sonra kismi indirme yeniden deneme icin korunur`() = runTest {
        val downloader = FakeDownloader(
            content = { mp3Bytes(8_000) },
            failWith = AudioDownloadException("İndirme kesildi", retryable = true),
            partialWriteBeforeFail = true,
        )
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        runCatching { executor(downloader, saver, tempFiles).execute(directItem()) {} }

        val tempFile = tempFiles.created.single()
        // Geçici dosya işlem kimliğiyle adlandırılır (Range ile devam edebilmek için).
        assertTrue(tempFile.name.startsWith("indirme-1"))
        assertTrue("Kısmi içerik yeniden deneme için saklanmalı", tempFile.isFile)
        assertTrue(tempFile.length() > 0L)
    }

    @Test
    fun `kalici indirme hatasi yeniden denenmez`() = runTest {
        val downloader = FakeDownloader(
            content = { mp3Bytes(8_000) },
            failWith = AudioDownloadException("Sunucu hatası (404)", retryable = false),
        )
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(downloader, saver, tempFiles).execute(directItem()) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertFalse((error as QueueTaskException).retryable)
        assertEquals(0, saver.calls)
    }

    @Test
    fun `desteklenmeyen uzanti indirilmez`() = runTest {
        val downloader = FakeDownloader({ mp3Bytes(8_000) })
        val saver = FakeSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))

        val error = runCatching {
            executor(downloader, saver, tempFiles).execute(directItem("https://ornek.com/dosya.zip")) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(0, downloader.calls)
        assertEquals(0, saver.calls)
    }
}
