package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.AudioMetadata
import com.ozzkkk.mp3topluindirici.data.convert.Id3TagWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** ID3v2.3 etiket yazıcısının doğrulanması (Türkçe karakterler dahil). */
class Id3TagWriterTest {

    @Test
    fun `baslik sanatci album ve yil cerceveleri yazilir`() {
        val metadata = AudioMetadata(
            title = "Şanlı Türkü",
            artist = "Şükrü Çağ",
            album = "İstanbul",
            year = "2024-05-01",
        )

        val bytes = Id3TagWriter.build(metadata)

        assertEquals("ID3", String(bytes, 0, 3, Charsets.US_ASCII))
        assertEquals(3, bytes[3].toInt())
        assertEquals(0, bytes[4].toInt())

        val frames = parseFrames(bytes)
        assertEquals("Şanlı Türkü", frames["TIT2"])
        assertEquals("Şükrü Çağ", frames["TPE1"])
        assertEquals("İstanbul", frames["TALB"])
        assertEquals("2024", frames["TYER"])
    }

    @Test
    fun `bos alanlar icin cerceve yazilmaz`() {
        val bytes = Id3TagWriter.build(AudioMetadata(title = "Yalnızca başlık", artist = " "))

        val frames = parseFrames(bytes)

        assertEquals("Yalnızca başlık", frames["TIT2"])
        assertNull(frames["TPE1"])
        assertNull(frames["TALB"])
    }

    @Test
    fun `etiket boyutu senkron guvenli formatta yazilir`() {
        val bytes = Id3TagWriter.build(AudioMetadata(title = "a".repeat(300)))

        val size = ((bytes[6].toInt() and 0x7F) shl 21) or
            ((bytes[7].toInt() and 0x7F) shl 14) or
            ((bytes[8].toInt() and 0x7F) shl 7) or
            (bytes[9].toInt() and 0x7F)

        assertEquals(bytes.size - 10, size)
    }

    @Test
    fun `bos metadata akisa yazilmaz`() {
        assertEquals(10, Id3TagWriter.build(AudioMetadata()).size)

        val target = ByteArrayOutputStream()
        Id3TagWriter.write(target, AudioMetadata())
        assertTrue("Boş etiket akışa yazılmamalı", target.size() == 0)
    }

    @Test
    fun `etiket akisa utf16 kodlamayla yazilir`() {
        val target = ByteArrayOutputStream()
        Id3TagWriter.write(target, AudioMetadata(title = "Deneme"))

        val bytes = target.toByteArray()
        assertTrue(bytes.size > 10)
        assertEquals("TIT2", String(bytes, 10, 4, Charsets.US_ASCII))
        // Çerçeve başlığı 10 bayt; hemen ardından kodlama baytı gelir.
        assertEquals(1, bytes[20].toInt())
        assertEquals("Deneme", parseFrames(bytes)["TIT2"])
    }

    /** ID3v2.3 çerçevelerini (id → metin) ayrıştırır. */
    private fun parseFrames(bytes: ByteArray): Map<String, String> {
        val frames = mutableMapOf<String, String>()
        var offset = 10
        while (offset + 10 <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            if (id.isBlank() || id[0] == '\u0000') break
            val size = ((bytes[offset + 4].toInt() and 0xFF) shl 24) or
                ((bytes[offset + 5].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 6].toInt() and 0xFF) shl 8) or
                (bytes[offset + 7].toInt() and 0xFF)
            val bodyStart = offset + 10
            val bodyEnd = bodyStart + size
            if (size <= 3 || bodyEnd > bytes.size) break
            // Gövde: kodlama baytı (1) + BOM + metin → BOM dahil edilerek çözülür.
            val text = String(bytes, bodyStart + 1, size - 1, Charsets.UTF_16)
            frames[id] = text
            offset = bodyEnd
        }
        return frames
    }
}
