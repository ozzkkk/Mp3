package com.ozzkkk.mp3topluindirici

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException
import com.ozzkkk.mp3topluindirici.data.convert.LameMp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cihazda **gerçek** LAME (libmp3lame_jni) kodlayıcısının çalıştığını doğrular.
 *
 * JVM birim testlerinde native kütüphane yüklenemez; bu test yalnızca cihazda/emülatörde çalışır:
 * `./gradlew connectedDebugAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
class LameEncoderDeviceTest {

    @Test
    fun nativeKutuphaneYuklenirVeSurumBildirir() {
        val encoder = LameMp3Encoder()

        assertTrue("LAME kütüphanesi cihazda yüklenmeli", encoder.isAvailable)
        val version = encoder.version
        assertTrue("Kodlayıcı sürümü bildirilmeli (gerçek: $version)", !version.isNullOrBlank())
        println("LAME sürümü: $version")
    }

    @Test
    fun pcmKodlanirVeGecerliMpegCercevesiUretilir() {
        val encoder = LameMp3Encoder()
        val session = encoder.open(Mp3EncoderConfig(44_100, 1, 128))
        val buffer = ByteArray(LameMp3Encoder.maxOutputBytes(8_192))
        var total = 0
        var firstByte = -1
        var secondByte = -1

        try {
            repeat(4) {
                val pcm = DeviceTestFiles.sinePcm(8_192, channels = 1)
                val written = session.encode(pcm, pcm.size, buffer)
                assertTrue("Kodlayıcı hata kodu döndü: $written", written >= 0)
                if (written > 0) {
                    if (firstByte < 0) {
                        firstByte = buffer[0].toInt() and 0xFF
                        secondByte = buffer[1].toInt() and 0xFF
                    }
                    total += written
                }
            }
            val tail = session.flush(buffer)
            assertTrue("Boşaltma negatif dönmemeli", tail >= 0)
            total += tail
        } finally {
            session.close()
        }

        assertTrue("Kodlanmış veri üretilmeli (gerçek: $total bayt)", total > 1_000)
        // LAME otomatik ID3 yazmaz: dosya doğrudan MPEG çerçeve eşleşmesiyle başlar.
        assertEquals("MPEG çerçeve eşleşmesi beklenirdi", 0xFF, firstByte)
        assertEquals("MPEG çerçeve eşleşmesi beklenirdi", 0xE0, secondByte and 0xE0)
    }

    @Test
    fun ikiOturumAyniAndaBagimsizKodlar() {
        val first = LameMp3Encoder().open(Mp3EncoderConfig(44_100, 2, 192))
        val second = LameMp3Encoder().open(Mp3EncoderConfig(44_100, 1, 96))
        val buffer = ByteArray(LameMp3Encoder.maxOutputBytes(16_384))
        try {
            val firstWritten = first.encode(DeviceTestFiles.sinePcm(4_096, channels = 2), 8_192, buffer)
            val secondWritten = second.encode(DeviceTestFiles.sinePcm(4_096, channels = 1), 4_096, buffer)
            assertTrue(firstWritten > 0)
            assertTrue(secondWritten > 0)
        } finally {
            first.close()
            second.close()
        }
    }

    @Test
    fun gecersizYapilandirmaAcikHataVerir() {
        val encoder = LameMp3Encoder()
        try {
            // 4 kanal desteklenmez: sessizce yanlış çıktı üretmek yerine hata beklenir.
            encoder.open(Mp3EncoderConfig(44_100, 4, 128))
            fail("Geçersiz kanal sayısı hata vermeliydi")
        } catch (error: AudioConversionException) {
            assertTrue(error.message!!.isNotBlank())
        }
    }
}
