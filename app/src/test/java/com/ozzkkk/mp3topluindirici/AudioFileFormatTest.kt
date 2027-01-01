package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidateDirectAudioUrlUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Biçim tanıma (MP3, M4A, WAV, OGG) ve doğrudan ses bağlantısı doğrulaması. */
class AudioFileFormatTest {

    private val validator = ValidateDirectAudioUrlUseCase()

    @Test
    fun `uzantidan dort bicim de taninir`() {
        assertEquals(AudioFileFormat.MP3, AudioFileFormat.fromUrl("https://ornek.com/a.mp3"))
        assertEquals(AudioFileFormat.M4A, AudioFileFormat.fromUrl("https://ornek.com/a.m4a"))
        assertEquals(AudioFileFormat.WAV, AudioFileFormat.fromUrl("https://ornek.com/a.WAV"))
        assertEquals(AudioFileFormat.OGG, AudioFileFormat.fromUrl("https://ornek.com/a.ogg"))
        assertNull(AudioFileFormat.fromUrl("https://ornek.com/a.txt"))
        assertNull(AudioFileFormat.fromUrl(null))
    }

    @Test
    fun `sorgu parametreleri uzanti tespitini bozmaz`() {
        assertEquals(
            AudioFileFormat.MP3,
            AudioFileFormat.fromUrl("https://ornek.com/dosya.mp3?token=abc&sure=10"),
        )
    }

    @Test
    fun `content type basligi taninir`() {
        assertEquals(AudioFileFormat.MP3, AudioFileFormat.fromContentType("audio/mpeg; charset=utf-8"))
        assertEquals(AudioFileFormat.M4A, AudioFileFormat.fromContentType("audio/mp4"))
        assertEquals(AudioFileFormat.WAV, AudioFileFormat.fromContentType("audio/x-wav"))
        assertEquals(AudioFileFormat.OGG, AudioFileFormat.fromContentType("application/ogg"))
        assertNull(AudioFileFormat.fromContentType("video/mp4"))
    }

    @Test
    fun `ilk baytlardan gercek bicim taninir`() {
        fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        assertEquals(
            AudioFileFormat.MP3,
            AudioFileFormat.fromMagicBytes("ID3\u0004\u0000".toByteArray(Charsets.ISO_8859_1)),
        )
        assertEquals(
            AudioFileFormat.MP3,
            AudioFileFormat.fromMagicBytes(bytes(0xFF, 0xFB, 0x90, 0x00)),
        )
        assertEquals(
            AudioFileFormat.M4A,
            AudioFileFormat.fromMagicBytes(bytes(0x00, 0x00, 0x00, 0x20, 0x66, 0x74, 0x79, 0x70)),
        )
        assertEquals(
            AudioFileFormat.WAV,
            AudioFileFormat.fromMagicBytes("RIFF\u0024\u0000\u0000\u0000WAVE".toByteArray(Charsets.ISO_8859_1)),
        )
        assertEquals(
            AudioFileFormat.OGG,
            AudioFileFormat.fromMagicBytes("OggS\u0000\u0002".toByteArray(Charsets.ISO_8859_1)),
        )
        assertNull(AudioFileFormat.fromMagicBytes(bytes(0x00, 0x01, 0x02, 0x03)))
    }

    @Test
    fun `gecerli dogrudan ses bagi kabul edilir`() {
        val result = validator("https://ornek.com/muzik/parca.m4a")

        assertTrue(result is DirectAudioUrlValidation.Valid)
        val link = (result as DirectAudioUrlValidation.Valid).link
        assertEquals(AudioFileFormat.M4A, link.format)
        assertEquals("parca.m4a", link.suggestedFileName)
    }

    @Test
    fun `youtube bagi ses indirmesi icin reddedilir`() {
        val result = validator("https://www.youtube.com/watch?v=abcdefghijk")

        assertEquals(
            DirectAudioUrlError.YOUTUBE_NOT_ALLOWED,
            (result as DirectAudioUrlValidation.Invalid).error,
        )
    }

    @Test
    fun `desteklenmeyen bicim ve sema reddedilir`() {
        assertEquals(
            DirectAudioUrlError.UNSUPPORTED_FORMAT,
            (validator("https://ornek.com/dosya.zip") as DirectAudioUrlValidation.Invalid).error,
        )
        assertEquals(
            DirectAudioUrlError.INVALID_SCHEME,
            (validator("ftp://ornek.com/dosya.mp3") as DirectAudioUrlValidation.Invalid).error,
        )
        assertEquals(
            DirectAudioUrlError.EMPTY,
            (validator("   ") as DirectAudioUrlValidation.Invalid).error,
        )
    }
}
