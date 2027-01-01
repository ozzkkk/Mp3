package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.PcmAudio
import com.ozzkkk.mp3topluindirici.data.convert.StreamingResampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** PCM kanal dönüşümü ve akış tabanlı yeniden örnekleme testleri. */
class PcmAudioTest {

    @Test
    fun `mono kaynak stereoya kopyalanir`() {
        val mono = shortArrayOf(100, -100, 0)

        val stereo = PcmAudio.toChannels(mono, frameCount = 3, sourceChannels = 1, targetChannels = 2)

        assertEquals(6, stereo.size)
        assertEquals(100, stereo[0].toInt())
        assertEquals(100, stereo[1].toInt())
        assertEquals(-100, stereo[2].toInt())
        assertEquals(0, stereo[5].toInt())
    }

    @Test
    fun `5_1 kaynak stereoya indirgenir`() {
        // L, R, C, LFE, Ls, Rs
        val pcm = shortArrayOf(1_000, 2_000, 400, 0, 0, 0)

        val stereo = PcmAudio.toChannels(pcm, frameCount = 1, sourceChannels = 6, targetChannels = 2)

        assertEquals(2, stereo.size)
        assertEquals(1_200, stereo[0].toInt())
        assertEquals(2_200, stereo[1].toInt())
    }

    @Test
    fun `stereo kaynak degistirilmez`() {
        val pcm = shortArrayOf(10, 20, 30, 40)

        val same = PcmAudio.toChannels(pcm, frameCount = 2, sourceChannels = 2, targetChannels = 2)

        assertSame(pcm, same)
    }

    @Test
    fun `kirmizi asimi kirpilir`() {
        // 6 kanal: L=30000, R=30000, C=20000 → L/R taşma sınırına dayanır.
        val pcm = shortArrayOf(30_000, 30_000, 20_000, 0, 0, 0)

        val stereo = PcmAudio.toChannels(pcm, frameCount = 1, sourceChannels = 6, targetChannels = 2)

        assertEquals(Short.MAX_VALUE.toInt(), stereo[0].toInt())
        assertEquals(Short.MAX_VALUE.toInt(), stereo[1].toInt())
    }

    @Test
    fun `yeniden ornekleme cikis uzunlugu oranla uyumlu`() {
        val resampler = StreamingResampler(channels = 1, inputRateHz = 96_000, outputRateHz = 44_100)
        val input = ShortArray(1_000) { (it % 1_000).toShort() }

        val output = resampler.process(input, 1_000)

        val expected = (1_000.0 * 44_100 / 96_000).toInt()
        assertTrue(
            "Beklenen ≈ $expected, gerçek ${output.size}",
            output.size in (expected - 3)..(expected + 3),
        )
    }

    @Test
    fun `parcali yeniden ornekleme toplam uzunlugu korur`() {
        val resampler = StreamingResampler(channels = 2, inputRateHz = 192_000, outputRateHz = 48_000)
        val totalFrames = 4_800
        var producedFrames = 0
        var fed = 0
        val chunkFrames = 512
        while (fed < totalFrames) {
            val frames = minOf(chunkFrames, totalFrames - fed)
            val pcm = ShortArray(frames * 2) { (it % 300).toShort() }
            producedFrames += resampler.process(pcm, frames).size / 2
            fed += frames
        }

        // 192 kHz → 48 kHz: çıkış çerçeve sayısı girişin yaklaşık 1/4'ü olmalı.
        val expected = totalFrames / 4
        assertTrue(
            "Beklenen ≈ $expected, gerçek $producedFrames",
            producedFrames in (expected - 8)..(expected + 8),
        )
    }

    @Test
    fun `yeniden ornekleme ornek degerlerini aralikta tutar`() {
        val resampler = StreamingResampler(channels = 1, inputRateHz = 88_200, outputRateHz = 44_100)
        val input = ShortArray(500) { Short.MAX_VALUE }

        val output = resampler.process(input, 500)

        assertTrue(output.isNotEmpty())
        assertTrue(output.all { it == Short.MAX_VALUE })
    }
}
