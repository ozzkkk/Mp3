package com.ozzkkk.mp3topluindirici

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Cihaz testleri için gerçek ses dosyası/PCM üretimi (harici varlık gerektirmez). */
object DeviceTestFiles {

    /** 16-bit PCM stereo WAV dosyası yazar (MediaExtractor `audio/raw` yoluyla çözülür). */
    fun sineWaveWav(
        target: File,
        seconds: Double = 1.0,
        sampleRate: Int = 44_100,
        channels: Int = 2,
        frequency: Double = 440.0,
    ) {
        val frames = (seconds * sampleRate).toInt()
        val bytesPerFrame = channels * 2
        val dataSize = frames * bytesPerFrame
        val buffer = ByteBuffer.allocate(HEADER_SIZE + dataSize).order(ByteOrder.LITTLE_ENDIAN)

        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)                                        // fmt parça boyutu
        buffer.putShort(1)                                       // PCM
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * bytesPerFrame)                // bayt/saniye
        buffer.putShort(bytesPerFrame.toShort())                 // blok hizalama
        buffer.putShort(16)                                      // bit/örnek
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)

        for (frame in 0 until frames) {
            val value = (sin(2 * PI * frequency * frame / sampleRate) * 12_000.0).toInt().toShort()
            repeat(channels) { buffer.putShort(value) }
        }

        target.parentFile?.mkdirs()
        target.writeBytes(buffer.array())
    }

    /** Sinüs dalgası PCM (interleaved) üretir. */
    fun sinePcm(samplesPerChannel: Int, channels: Int = 1, frequency: Double = 440.0, sampleRate: Int = 44_100): ShortArray {
        val pcm = ShortArray(samplesPerChannel * channels)
        for (frame in 0 until samplesPerChannel) {
            val value = (sin(2 * PI * frequency * frame / sampleRate) * 12_000.0).toInt().toShort()
            for (channel in 0 until channels) {
                pcm[frame * channels + channel] = value
            }
        }
        return pcm
    }

    /** MP3 baytlarını (ID3 olmadan) üretir: gerçek LAME kodlayıcı kullanır. */
    fun encodeMp3Bytes(
        totalFrames: Int = 44_100,
        channels: Int = 1,
        bitrateKbps: Int = 128,
        sampleRate: Int = 44_100,
    ): ByteArray {
        val encoder = com.ozzkkk.mp3topluindirici.data.convert.LameMp3Encoder()
        check(encoder.isAvailable) { "LAME kütüphanesi bu cihazda yüklenemedi." }
        val session = encoder.open(
            com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig(
                inputSampleRateHz = sampleRate,
                channels = channels,
                bitrateKbps = bitrateKbps,
            ),
        )
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(com.ozzkkk.mp3topluindirici.data.convert.LameMp3Encoder.maxOutputBytes(8_192 * channels))
        try {
            var produced = 0
            while (produced < totalFrames) {
                val count = minOf(8_192, totalFrames - produced)
                val pcm = sinePcm(count, channels, sampleRate = sampleRate)
                val written = session.encode(pcm, pcm.size, buffer)
                if (written > 0) output.write(buffer, 0, written)
                produced += count
            }
            val tail = session.flush(buffer)
            if (tail > 0) output.write(buffer, 0, tail)
        } finally {
            session.close()
        }
        return output.toByteArray()
    }

    private const val HEADER_SIZE = 44
}
