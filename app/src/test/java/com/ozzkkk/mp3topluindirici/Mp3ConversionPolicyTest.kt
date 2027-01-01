package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.LameMp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionErrorKind
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.usecase.mp3ConversionTarget
import com.ozzkkk.mp3topluindirici.domain.usecase.requiresReEncoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ayarların (AudioSettings) dönüştürme motoruna bağlanması ve kodlayıcı sınırları. */
class Mp3ConversionPolicyTest {

    @Test
    fun `mp3 seciliyken kalite bit hizina donusur`() {
        val low = AudioSettings(outputFormat = AudioFormat.MP3, quality = AudioQuality.LOW)
        val medium = AudioSettings(outputFormat = AudioFormat.MP3, quality = AudioQuality.MEDIUM)
        val high = AudioSettings(outputFormat = AudioFormat.MP3, quality = AudioQuality.HIGH)

        assertEquals(128, low.mp3ConversionTarget()?.bitrateKbps)
        assertEquals(192, medium.mp3ConversionTarget()?.bitrateKbps)
        assertEquals(320, high.mp3ConversionTarget()?.bitrateKbps)
        assertEquals(44_100, high.mp3ConversionTarget()?.sampleRateHz)
    }

    @Test
    fun `mp3 disi bicimde donusturme hedefi yok`() {
        AudioFormat.entries.filter { it != AudioFormat.MP3 }.forEach { format ->
            assertNull(AudioSettings(outputFormat = format).mp3ConversionTarget())
        }
    }

    @Test
    fun `mp3 kaynagi yeniden kodlanmaz`() {
        val settings = AudioSettings(outputFormat = AudioFormat.MP3)

        assertFalse(settings.requiresReEncoding(inputIsMp3 = true))
        assertTrue(settings.requiresReEncoding(inputIsMp3 = false))
        assertFalse(
            AudioSettings(outputFormat = AudioFormat.OGG).requiresReEncoding(inputIsMp3 = false),
        )
    }

    @Test
    fun `jvm ortaminda native kodlayici yuklenemez ve sahte cikti uretilmez`() {
        val encoder = LameMp3Encoder()

        // Birim testleri JVM'de çalışır; libmp3lame_jni.so yalnızca Android'de bulunur.
        assertFalse(encoder.isAvailable)
        assertNull(encoder.version)

        val error = runCatching {
            encoder.open(Mp3EncoderConfig(44_100, 2, 192))
        }.exceptionOrNull()

        assertTrue(error is AudioConversionException)
        assertEquals(
            AudioConversionErrorKind.ENCODER_UNAVAILABLE,
            (error as AudioConversionException).kind,
        )
    }

    @Test
    fun `cikti tamponu boyutu lame formulu ile hesaplanir`() {
        assertEquals(8_450, LameMp3Encoder.maxOutputBytes(1_000))
        assertTrue(LameMp3Encoder.maxOutputBytes(0) > 0)
    }

    @Test
    fun `lame giris orani siniri 48 khz`() {
        assertEquals(48_000, LameMp3Encoder.MAX_INPUT_SAMPLE_RATE_HZ)
        assertEquals(44_100, LameMp3Encoder.OUTPUT_SAMPLE_RATE_HZ)
    }
}
