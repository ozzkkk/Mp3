package com.ozzkkk.mp3topluindirici

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ozzkkk.mp3topluindirici.data.convert.AudioMetadata
import com.ozzkkk.mp3topluindirici.data.convert.Id3TagWriter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Cihazda ID3 etiketlerinin **gerçekten** yazıldığını ve sistemin (`MediaMetadataRetriever`, VLC'nin
 * kullandığı alanlar) tarafından okunabildiğini doğrular.
 *
 * Akış: LAME ile gerçek MP3 üretilir → `Id3TagWriter` ile ID3v2.3 eklenir → etiketler geri okunur.
 * Kaynakta olmayan alanlar için değer **uydurulmaz**; boş kalması beklenir.
 */
@RunWith(AndroidJUnit4::class)
class Id3TagDeviceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = mutableListOf<File>()

    @After
    fun cleanUp() {
        files.forEach { runCatching { it.delete() } }
        files.clear()
    }

    private fun taggedMp3(metadata: AudioMetadata): File {
        val audio = DeviceTestFiles.encodeMp3Bytes(totalFrames = 44_100, channels = 1)
        assertTrue("Kodlanmış ses verisi boş olmamalı", audio.isNotEmpty())

        val output = ByteArrayOutputStream()
        Id3TagWriter.write(output, metadata)
        output.write(audio)

        val file = File(context.cacheDir, "etiket-test-${System.currentTimeMillis()}.mp3")
        file.writeBytes(output.toByteArray())
        files += file
        return file
    }

    private fun readMetadata(file: File): Map<String, String?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            mapOf(
                "title" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                "artist" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                "album" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                "year" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                "duration" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION),
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    @Test
    fun turkceEtiketlerYazilirVeSistemTarafindanOkunur() {
        val file = taggedMp3(
            AudioMetadata(
                title = "Şanlı Türkü",
                artist = "Şükrü Çağ",
                album = "İstanbul",
                year = "2024",
            ),
        )

        val metadata = readMetadata(file)

        assertEquals("Şanlı Türkü", metadata["title"])
        assertEquals("Şükrü Çağ", metadata["artist"])
        assertEquals("İstanbul", metadata["album"])
        assertEquals("2024", metadata["year"])
        val duration = metadata["duration"]?.toLongOrNull() ?: 0L
        assertTrue("Süre okunabilmeli (gerçek: $duration ms)", duration in 500L..2_000L)
    }

    @Test
    fun kaynaktaOlmayanAlanlarUydurulmaz() {
        val file = taggedMp3(AudioMetadata(title = "Yalnızca başlık"))

        val metadata = readMetadata(file)

        assertEquals("Yalnızca başlık", metadata["title"])
        assertNull("Sanatçı bilgisi uydurulmamalı", metadata["artist"])
        assertNull("Albüm bilgisi uydurulmamalı", metadata["album"])
    }

    @Test
    fun etiketliDosyaVlcIleUyumluId3BasligiTasir() {
        val file = taggedMp3(AudioMetadata(title = "Başlık"))

        val header = ByteArray(10)
        file.inputStream().use { it.read(header) }

        assertEquals("ID3", String(header, 0, 3, Charsets.US_ASCII))
        assertEquals("ID3v2.3 beklenirdi", 3, header[3].toInt())
        assertEquals("Etiket bayrakları 0 olmalı", 0, header[5].toInt())
    }
}
