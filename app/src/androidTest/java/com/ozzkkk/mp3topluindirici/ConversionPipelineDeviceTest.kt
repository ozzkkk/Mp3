package com.ozzkkk.mp3topluindirici

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.LameMp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.MediaCodecPcmDecoder
import com.ozzkkk.mp3topluindirici.data.convert.NoAudioMetadataReader
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozkkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozkkkk.mp3topluindirici.domain.model.AudioSettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Cihazda **uçtan uca** dönüştürme: gerçek `MediaExtractor`/`MediaCodec` (WAV) → gerçek LAME →
 * ID3 yazımı → sistemin dosyayı süre/etiketle okuyabilmesi.
 *
 * Bu test, cihazın kendi çözücüsünü ve native kodlayıcıyı birlikte kullanır; JVM'de çalıştırılamaz.
 */
@RunWith(AndroidJUnit4::class)
class ConversionPipelineDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = mutableListOf<File>()

    private val settings = AudioSettings(
        outputFormat = AudioFormat.MP3,
        quality = AudioQuality.MEDIUM,
        normalizeVolume = false,
    )

    @After
    fun cleanUp() {
        files.forEach { runCatching { it.delete() } }
        files.clear()
    }

    private fun tempFile(name: String): File =
        File(context.cacheDir, name).also { files += it }

    @Test
    fun wavDosyasiMp3eDonusturulurVeOynatilabilir() = runBlocking {
        val source = tempFile("kaynak-${System.currentTimeMillis()}.wav")
        DeviceTestFiles.sineWaveWav(source, seconds = 1.0)
        val target = tempFile("cikti-${System.currentTimeMillis()}.mp3")

        val pipeline = AudioConversionPipeline(
            decoder = MediaCodecPcmDecoder(),
            encoder = LameMp3Encoder(),
            metadataReader = NoAudioMetadataReader,
        )
        val progress = mutableListOf<Int>()

        val result = pipeline.convert(source, target, settings) { value -> progress += value }

        assertTrue("Çıktı dosyası oluşmalı", result.file.isFile && result.file.length() > 1_000)
        assertEquals("İlerleme 100 ile bitmeli", 100, progress.last())
        assertEquals(AudioFormat.MP3, settings.outputFormat)

        val header = ByteArray(3)
        result.file.inputStream().use { it.read(header) }
        assertEquals("ID3 etiketi dosya başında olmalı", "ID3", String(header, 0, 3, Charsets.US_ASCII))

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(result.file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            assertTrue("Süre okunabilmeli (gerçek: $duration ms)", duration in 500L..2_500L)
            // Kaynakta etiket yok: yalnızca dosya adından türetilen başlık yazılır, diğerleri boş kalır.
            assertEquals(source.nameWithoutExtension, retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            assertNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
            assertNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
        } finally {
            runCatching { retriever.release() }
        }
    }

    @Test
    fun zatenMp3OlanKaynakYenidenKodlanmaz() = runBlocking {
        val source = tempFile("hazir-${System.currentTimeMillis()}.mp3")
        source.writeBytes(DeviceTestFiles.encodeMp3Bytes(totalFrames = 22_050, channels = 1))
        val target = tempFile("kopya-${System.currentTimeMillis()}.mp3")
        val pipeline = AudioConversionPipeline(
            decoder = MediaCodecPcmDecoder(),
            encoder = LameMp3Encoder(),
            metadataReader = NoAudioMetadataReader,
        )

        val result = pipeline.convert(source, target, settings) {}

        assertTrue("Kopya üretilmeli", result.file.isFile)
        assertFalse("Yeniden kodlanmamalı", result.converted)
        assertTrue(
            "Baytlar birebir korunmalı",
            source.readBytes().contentEquals(result.file.readBytes()),
        )
    }

    @Test
    fun desteklenmeyenDosyaAcikHataVerir() = runBlocking {
        val source = tempFile("bozuk-${System.currentTimeMillis()}.bin")
        source.writeBytes("bu bir ses dosyasi degil".toByteArray())
        val target = tempFile("bos-${System.currentTimeMillis()}.mp3")
        val pipeline = AudioConversionPipeline(
            decoder = MediaCodecPcmDecoder(),
            encoder = LameMp3Encoder(),
            metadataReader = NoAudioMetadataReader,
        )

        val error = runCatching { pipeline.convert(source, target, settings) {} }.exceptionOrNull()

        assertTrue("Açıklayıcı hata beklenirdi", error is com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException)
        assertFalse("Yarım çıktı bırakılmamalı", target.exists())
    }
}
