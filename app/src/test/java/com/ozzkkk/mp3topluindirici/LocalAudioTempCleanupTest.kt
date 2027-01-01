package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.LocalTempFileCleaner
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncodeSession
import com.ozzkkk.mp3topluindirici.data.convert.Mp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig
import com.ozzkkk.mp3topluindirici.data.convert.OutputFileName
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 7. aşama: yerel dönüştürmede geçici dosya yönetimi ve çıktı adlandırması.
 *
 * Doğrulananlar: başarı/iptal/hata sonrası geçici kaynak kopyasının silinmesi, kullanıcı kaynak
 * dosyasının hiçbir koşulda silinmemesi, aynı adlı iki farklı kaynağın güvenli numaralandırılması.
 */
class LocalAudioTempCleanupTest {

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

    // ------------------------------------------------------------------ fakes

    /** `LocalConversionImporter` davranışını taklit eder: yalnızca önbellek kökündeki kopyaları siler. */
    private class CacheAwareCleaner(private val importsRoot: File) : LocalTempFileCleaner {
        val deletionAttempts = mutableListOf<File>()
        val deleted = mutableListOf<File>()

        override fun isManagedCopy(file: File): Boolean =
            file.canonicalPath.startsWith(importsRoot.canonicalPath + File.separator)

        override fun deleteImportedCopy(file: File): Boolean {
            deletionAttempts += file
            if (!isManagedCopy(file)) return false
            val removed = file.delete()
            if (removed) deleted += file
            return removed
        }
    }

    /** MediaStore ad çakışma politikasını (`OutputFileName`) taklit eden saver. */
    private class NumberingSaver : AudioFileSaver {
        val existing = mutableSetOf<String>()
        val savedNames = mutableListOf<String>()
        val savedBytes = mutableListOf<ByteArray>()

        override suspend fun save(sourceFile: File, displayName: String, mimeType: String): SavedAudio {
            assertTrue("Kayıt anında geçici çıktı mevcut olmalı", sourceFile.isFile)
            val name = OutputFileName.firstAvailable(displayName, existing)
            existing += name
            savedNames += name
            savedBytes += sourceFile.readBytes()
            return SavedAudio("content://media/audio/$name", name, sourceFile.length())
        }
    }

    private class SilentDecoder(private val cancelAfterChunks: Int? = null, private val job: Job? = null) : PcmDecoder {
        override suspend fun decode(
            source: File,
            onFormat: suspend (PcmFormat) -> Unit,
            onChunk: suspend (PcmChunk) -> Unit,
        ) {
            onFormat(PcmFormat(44_100, 2, 1_000_000))
            repeat(6) { index ->
                if (cancelAfterChunks != null && index == cancelAfterChunks) {
                    job?.cancel()
                }
                val samples = ShortArray(2_048) { 4_000 }
                onChunk(PcmChunk(index * 150_000L, samples, samples.size, 2))
            }
        }
    }

    private class StubEncoder(override val isAvailable: Boolean = true) : Mp3Encoder {
        override val version: String? = if (isAvailable) "test" else null

        override fun open(config: Mp3EncoderConfig): Mp3EncodeSession = object : Mp3EncodeSession {
            override fun encode(pcm: ShortArray, count: Int, out: ByteArray): Int {
                val written = minOf(1_000, out.size)
                for (index in 0 until written) out[index] = 0x44
                return written
            }

            override fun flush(out: ByteArray): Int = 0
            override fun close() = Unit
        }
    }

    private class FixedTempFiles(private val directory: File) : LocalConversionTempFileProvider {
        val created = mutableListOf<File>()
        override fun createTempFile(suggestedName: String): File =
            File(directory, suggestedName).also { created += it }
    }

    // ---------------------------------------------------------------- helpers

    private fun importsRoot(): File = tempFolder.newFolder("imports")

    /** İçe aktarılmış geçici kopya (uygulama önbelleği). */
    private fun importedCopy(root: File, job: String, name: String, bytes: ByteArray): File {
        val directory = File(root, job).apply { mkdirs() }
        return File(directory, name).apply { writeBytes(bytes) }
    }

    private fun m4aBytes(size: Int = 3_000, seed: Int = 7): ByteArray {
        val bytes = ByteArray(size) { ((it + seed) % 211).toByte() }
        "ftyp".toByteArray(Charsets.US_ASCII).copyInto(bytes, 4)
        return bytes
    }

    private fun mp3Bytes(size: Int = 3_000): ByteArray {
        val bytes = ByteArray(size) { (it % 199).toByte() }
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        return bytes
    }

    private fun localItem(source: File, id: String) = QueueItem(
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
        decoder: PcmDecoder,
        cleaner: LocalTempFileCleaner?,
    ) = LocalAudioQueueTaskExecutor(
        permissionPolicy = permissionPolicy,
        converter = AudioConversionPipeline(decoder, encoder),
        saver = saver,
        settingsProvider = settingsProvider,
        tempFiles = tempFiles,
        importCleaner = cleaner,
    )

    // ------------------------------------------------------------------ tests

    @Test
    fun `basarili donusumde gecici kaynak kopyasi silinir_kullanici dosyasi korunur`() = runTest {
        val root = importsRoot()
        val imported = importedCopy(root, "is-1", "Over_the_Horizon.m4a", m4aBytes())
        val saver = NumberingSaver()
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val cleaner = CacheAwareCleaner(root)

        executor(StubEncoder(), saver, tempFiles, SilentDecoder(), cleaner)
            .execute(localItem(imported, "is-1")) {}

        assertEquals(listOf("Over_the_Horizon.mp3"), saver.savedNames)
        assertFalse("Geçici kopya silinmeli", imported.exists())
        assertEquals(listOf(imported), cleaner.deleted)
        // Dönüştürme çıktısı da geçicidir.
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `kullanicinin kaynak dosyasi hicbir kosulda silinmez`() = runTest {
        val root = importsRoot()
        val imported = importedCopy(root, "is-2", "parca.m4a", m4aBytes())
        val userSource = tempFolder.newFile("kullanicinin-dosyasi.m4a").apply { writeBytes(m4aBytes()) }
        val cleaner = CacheAwareCleaner(root)

        // Kullanıcı dosyası temizleyiciye verilse bile silinmemeli (yol denetimi).
        assertFalse(cleaner.deleteImportedCopy(userSource))
        assertTrue("Kullanıcı dosyası korunmalı", userSource.exists())

        executor(
            StubEncoder(),
            NumberingSaver(),
            FixedTempFiles(tempFolder.newFolder("tmp")),
            SilentDecoder(),
            cleaner,
        ).execute(localItem(imported, "is-2")) {}

        assertTrue(userSource.exists())
        assertFalse(imported.exists())
    }

    @Test
    fun `ayni isimli iki farkli kaynak dosyasi guvenli numaralandirilir`() = runTest {
        val root = importsRoot()
        val first = importedCopy(root, "is-a", "parca.m4a", m4aBytes(seed = 3))
        val second = importedCopy(root, "is-b", "parca.m4a", m4aBytes(seed = 90))
        val saver = NumberingSaver()
        val cleaner = CacheAwareCleaner(root)
        val executor = executor(
            StubEncoder(),
            saver,
            FixedTempFiles(tempFolder.newFolder("tmp")),
            SilentDecoder(),
            cleaner,
        )

        executor.execute(localItem(first, "is-a")) {}
        executor.execute(localItem(second, "is-b")) {}

        assertEquals(listOf("parca.mp3", "parca (1).mp3"), saver.savedNames)
        assertEquals(2, saver.savedBytes.size)
        saver.savedBytes.forEach { bytes ->
            assertEquals("ID3", String(bytes, 0, 3, Charsets.US_ASCII))
        }
        // Üzerine yazılmadı: iki ayrı kayıt oluştu.
        assertEquals(2, saver.existing.size)
        assertFalse(first.exists())
        assertFalse(second.exists())
    }

    @Test
    fun `donusum hatasinda gecici dosyalar temizlenir`() = runTest {
        val root = importsRoot()
        val imported = importedCopy(root, "is-3", "bozuk.m4a", m4aBytes())
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val cleaner = CacheAwareCleaner(root)
        val saver = NumberingSaver()

        val error = runCatching {
            executor(StubEncoder(isAvailable = false), saver, tempFiles, SilentDecoder(), cleaner)
                .execute(localItem(imported, "is-3")) {}
        }.exceptionOrNull()

        assertTrue(error is QueueTaskException)
        assertEquals(QueueErrorReason.CONVERSION_FAILED, (error as QueueTaskException).reason)
        assertEquals(0, saver.savedNames.size)
        assertFalse("Hata sonrası geçici kopya silinmeli", imported.exists())
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `iptal edilen iste gecici dosyalar temizlenir`() = runTest {
        val root = importsRoot()
        val imported = importedCopy(root, "is-4", "iptal.m4a", m4aBytes())
        val tempFiles = FixedTempFiles(tempFolder.newFolder("tmp"))
        val cleaner = CacheAwareCleaner(root)
        val saver = NumberingSaver()

        val parentJob = Job()
        val scope = CoroutineScope(coroutineContext + parentJob)
        val executor = executor(
            encoder = StubEncoder(),
            saver = saver,
            tempFiles = tempFiles,
            decoder = SilentDecoder(cancelAfterChunks = 2, job = parentJob),
            cleaner = cleaner,
        )

        val deferred = scope.async { executor.execute(localItem(imported, "is-4")) {} }
        val error = runCatching { deferred.await() }.exceptionOrNull()

        assertTrue("İptal CancellationException olarak yayılmalı", error is CancellationException)
        assertEquals(0, saver.savedNames.size)
        assertFalse("İptal sonrası geçici kopya silinmeli", imported.exists())
        assertTrue(tempFiles.created.all { !it.exists() })
    }

    @Test
    fun `zaten mp3 olan yerel dosyanin gecici kopyasi da temizlenir`() = runTest {
        val root = importsRoot()
        val imported = importedCopy(root, "is-5", "hazir.mp3", mp3Bytes())
        val cleaner = CacheAwareCleaner(root)
        val saver = NumberingSaver()
        val progress = mutableListOf<Int>()

        executor(
            StubEncoder(),
            saver,
            FixedTempFiles(tempFolder.newFolder("tmp")),
            SilentDecoder(),
            cleaner,
        ).execute(localItem(imported, "is-5")) { value -> progress += value }

        assertEquals(100, progress.last())
        assertEquals(0, saver.savedNames.size) // MP3 kaynağı yeniden kodlanmaz
        assertFalse(imported.exists())
    }

    @Test
    fun `temizleyici yoksa dosya silinmez`() = runTest {
        val userSource = tempFolder.newFile("kullanici-2.m4a").apply { writeBytes(m4aBytes()) }

        executor(
            StubEncoder(),
            NumberingSaver(),
            FixedTempFiles(tempFolder.newFolder("tmp")),
            SilentDecoder(),
            cleaner = null,
        ).execute(localItem(userSource, "is-6")) {}

        assertTrue("Temizleyici yokken hiçbir dosya silinmemeli", userSource.exists())
    }
}
