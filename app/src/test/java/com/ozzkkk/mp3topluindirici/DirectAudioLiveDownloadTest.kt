package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.HttpAudioDownloader
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidateDirectAudioUrlUseCase
import com.ozzkkk.mp3topluindirici.data.download.HttpAudioLinkProbe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Gerçek ve izinli bir MP3 bağlantısıyla uçtan uca indirme testi.
 *
 * Varsayılan adres, kamuya açık (kamu malı) 1 saniyelik sessizlik MP3 dosyasıdır
 * (`anars/blank-audio`, 37 KB, ID3 başlıklı). CI ve yerel geliştirmede gerçekten indirilir;
 * `MP3_TEST_URL` ortam değişkeniyle kendi izinli bağlantınızı kullanabilirsiniz.
 *
 * Akış: URL doğrulama → izin politikası → bağlantı sorgusu (boyut/tür) → gerçek akış indirme
 * → içerik doğrulama (magic bytes). MediaStore'a yazma cihaz gerektirdiği için burada yer almaz.
 */
class DirectAudioLiveDownloadTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /** Kamu malı 1 sn sessizlik MP3'ü (ID3 başlıklı, 37 KB). */
    private val defaultPublicSampleUrl =
        "https://github.com/anars/blank-audio/raw/master/1-second-of-silence.mp3"

    private val testUrl: String =
        System.getenv("MP3_TEST_URL")?.takeIf { it.isNotBlank() } ?: defaultPublicSampleUrl

    @Test(timeout = 120_000)
    fun `gercek mp3 bagi indirilir ve icerik dogrulanir`() = runBlocking {

        // 1) Bağlantı doğrulanır (YouTube dışı, desteklenen uzantı, http/https).
        val validation = ValidateDirectAudioUrlUseCase()(testUrl)
        assertTrue("Bağlantı doğrulanamadı: $validation", validation is DirectAudioUrlValidation.Valid)
        val link = (validation as DirectAudioUrlValidation.Valid).link

        // 2) İzin politikası bu kaynağı gerçekten indirilebilir buluyor mu?
        val item = QueueItem(
            id = "canli-test",
            title = link.suggestedFileName,
            sourceUrl = link.url,
            kind = QueueItemKind.DIRECT_AUDIO,
        )
        assertTrue(AudioSourcePermissionPolicy().canSchedule(item))

        // 3) Sunucudan gerçek dosya bilgisi okunur.
        val probe = HttpAudioLinkProbe()
        val info = probe.probe(link.url)
        assertNotNull("Sunucu içerik türü bildirmedi", info.contentType)

        // 4) Dosya gerçekten indirilir (akış, düşük bellek) ve ilerleme baytlardan gelir.
        val target = File(tempFolder.newFolder("canli"), "canli.${link.format.extension}")
        val progressValues = mutableListOf<Int>()
        val result = HttpAudioDownloader().download(link.url, target) { progress ->
            progressValues += progress.percent
        }

        assertTrue("İndirilen dosya boş", target.length() > 0L)
        assertEquals(target.length(), result.totalBytes)
        assertEquals(100, progressValues.last())
        info.sizeBytes?.let { declared ->
            assertEquals("Sunucunun bildirdiği boyut ile indirilen boyut farklı", declared, target.length())
        }

        // 5) İçerik gerçekten ses dosyası mı? İlk baytlardan (magic bytes) doğrulanır.
        val header = target.inputStream().use { stream ->
            val buffer = ByteArray(16)
            val read = stream.read(buffer)
            buffer.copyOf(read.coerceAtLeast(0))
        }
        val detected = AudioFileFormat.fromMagicBytes(header)
        assertNotNull("İndirilen içerik tanınan bir ses biçimi değil", detected)
    }
}
