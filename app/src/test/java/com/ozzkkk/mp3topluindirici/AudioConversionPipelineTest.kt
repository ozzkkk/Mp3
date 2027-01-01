package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionErrorKind
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionException
import com.ozzkkk.mp3topluindirici.data.convert.AudioConversionPipeline
import com.ozzkkk.mp3topluindirici.data.convert.AudioMetadata
import com.ozzkkk.mp3topluindirici.data.convert.AudioMetadataReader
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncodeSession
import com.ozzkkk.mp3topluindirici.data.convert.Mp3Encoder
import com.ozzkkk.mp3topluindirici.data.convert.Mp3EncoderConfig
import com.ozzkkk.mp3topluindirici.data.convert.PcmChunk
import com.ozzkkk.mp3topluindirici.data.convert.PcmDecoder
import com.ozzkkk.mp3topluindirici.data.convert.PcmFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs

/**
 * Dönüştürme hattı testleri: gerçek MediaCodec/LAME yerine taklit çözücü/kodlayıcı kullanılır.
 *
 * Kapsam: MP3/M4A ayrımı, ayar → kodlayıcı eşlemesi, ID3 yazımı, ilerleme, iptal, hata yönetimi ve
 * büyük dosyada bellek sabitliği (yeniden kullanılan çıktı tamponu).
 */
class AudioConversionPipelineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val mp3Settings = AudioSettings(
        outputFormat = AudioFormat.MP3,
        quality = AudioQuality.MEDIUM,
        normalizeVolume = false,
    )

    // ------------------------------------------------------------------ fakes

    private class FakePcmDecoder(
        private val sampleRateHz: Int = 44_100,
        private val channels: Int = 2,
        private val durationUs: Long = 1_000_000,
        private val chunkCount: Int = 4,
        private val framesPerChunk: Int = 1_024,
        private val peak: Short = 16_000,
        private val failWith: AudioConversionException? = null,
        private val onChunkIndex: ((Int) -> Unit)? = null,
    ) : PcmDecoder {
        var decodeCalls = 0
        var decodedFrames = 0L

        override suspend fun decode(
            source: File,
            onFormat: suspend (PcmFormat) -> Unit,
            onChunk: suspend (PcmChunk) -> Unit,
        ) {
            decodeCalls += 1
            failWith?.let { throw it }
            onFormat(PcmFormat(sampleRateHz, channels, durationUs))
            for (index in 0 until chunkCount) {
                onChunkIndex?.invoke(index)
                val samples = ShortArray(framesPerChunk * channels) { peak }
                onChunk(
                    PcmChunk(
                        positionUs = durationUs * index / chunkCount,
                        samples = samples,
                        sampleCount = samples.size,
                        channels = channels,
                    ),
                )
                decodedFrames += framesPerChunk
            }
        }
    }

    private class FakeMp3Encoder(
        override val isAvailable: Boolean = true,
        private val bytesPerEncode: Int = 2_000,
        private val failOnEncodeCall: Int? = null,
    ) : Mp3Encoder {

        override val version: String? = if (isAvailable) "test-3.100" else null

        var openCalls = 0
        var encodeCalls = 0
        var closed = false
        var maxOutBufferSize = 0
        var maxAbsSample = 0
        var totalSamplesEncoded = 0L
        val configs = mutableListOf<Mp3EncoderConfig>()

        override fun open(config: Mp3EncoderConfig): Mp3EncodeSession {
            openCalls += 1
            configs += config
            return object : Mp3EncodeSession {
                override fun encode(pcm: ShortArray, count: Int, out: ByteArray): Int {
                    encodeCalls += 1
                    maxOutBufferSize = maxOf(maxOutBufferSize, out.size)
                    totalSamplesEncoded += count
                    for (index in 0 until count) {
                        val value = abs(pcm[index].toInt())
                        if (value > maxAbsSample) maxAbsSample = value
                    }
                    if (failOnEncodeCall == encodeCalls) {
                        throw AudioConversionException(
                            message = "kodlama hatası",
                            kind = AudioConversionErrorKind.ENCODER_FAILED,
                        )
                    }
                    val written = minOf(bytesPerEncode, out.size)
                    for (index in 0 until written) out[index] = 0x55
                    return written
                }

                override fun flush(out: ByteArray): Int {
                    val written = minOf(256, out.size)
                    for (index in 0 until written) out[index] = 0x55
                    return written
                }

                override fun close() {
                    closed = true
                }
            }
        }
    }

    private class FakeMetadataReader(private val metadata: AudioMetadata) : AudioMetadataReader {
        var calls = 0
        override fun read(source: File): AudioMetadata {
            calls += 1
            return metadata
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun m4aBytes(size: Int = 4_096): ByteArray {
        val bytes = ByteArray(size) { (it % 241).toByte() }
        bytes[0] = 0x00
        bytes[1] = 0x00
        bytes[2] = 0x00
        bytes[3] = 0x20
        "ftyp".toByteArray(Charsets.US_ASCII).copyInto(bytes, 4)
        return bytes
    }

    private fun mp3Bytes(size: Int = 4_096): ByteArray {
        val bytes = ByteArray(size) { (it % 239).toByte() }
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        return bytes
    }

    private fun sourceFile(name: String = "parca.m4a", bytes: ByteArray = m4aBytes()): File =
        tempFolder.newFile(name).apply { writeBytes(bytes) }

    private fun targetFile(name: String = "cikti.mp3"): File = File(tempFolder.root, name)

    // ------------------------------------------------------------------ tests

    @Test
    fun `m4a kaynagi mp3e donusturulur ve ayarlar kodlayiciya aktarilir`() = runTest {
        val encoder = FakeMp3Encoder()
        val pipeline = AudioConversionPipeline(
            decoder = FakePcmDecoder(),
            encoder = encoder,
            metadataReader = FakeMetadataReader(
                AudioMetadata(title = "Şanlı Türkü", artist = "Sanatçı", album = "Albüm"),
            ),
        )

        val result = pipeline.convert(sourceFile(), targetFile(), mp3Settings)

        assertEquals(1, encoder.openCalls)
        assertEquals(2, encoder.configs.single().channels)
        // AudioQuality.MEDIUM → 192 kbps (ayarların motora bağlandığının kanıtı).
        assertEquals(192, encoder.configs.single().bitrateKbps)
        assertEquals(44_100, encoder.configs.single().inputSampleRateHz)
        assertTrue(encoder.closed)

        assertEquals(AudioFileFormat.MP3, result.outputFormat)
        assertEquals(AudioFileFormat.M4A, result.inputFormat)
        assertTrue(result.converted)
        assertEquals(192, result.bitrateKbps)
        assertEquals(1.0f, result.normalizationGain, 0.0001f)

        val bytes = result.file.readBytes()
        // ID3v2.3 başlığı dosyanın başında olmalı.
        assertEquals("ID3", String(bytes, 0, 3, Charsets.US_ASCII))
        assertEquals(3, bytes[3].toInt())
        assertTrue("Etiket başlığı yazılmalı", String(bytes, 0, 64, Charsets.ISO_8859_1).contains("TIT2"))
        assertTrue("Kodlanmış ses verisi yazılmalı", bytes.size > 2_000)
    }

    @Test
    fun `mp3 kaynagi yeniden kodlanmaz bayt kopyalanir`() = runTest {
        val encoder = FakeMp3Encoder()
        val decoder = FakePcmDecoder()
        val bytes = mp3Bytes()
        val source = sourceFile("mevcut.mp3", bytes)
        val pipeline = AudioConversionPipeline(decoder, encoder)

        val result = pipeline.convert(source, targetFile(), mp3Settings)

        assertFalse(result.converted)
        assertEquals(0, encoder.openCalls)
        assertEquals(0, decoder.decodeCalls)
        assertEquals(AudioFileFormat.MP3, result.outputFormat)
        assertTrue(bytes.contentEquals(result.file.readBytes()))
    }

    @Test
    fun `mp3 disi cikis bicimi secilmisse donusturme yapilmaz`() = runTest {
        val pipeline = AudioConversionPipeline(FakePcmDecoder(), FakeMp3Encoder())
        val settings = mp3Settings.copy(outputFormat = AudioFormat.WAV)

        val error = runCatching {
            pipeline.convert(sourceFile(), targetFile(), settings)
        }.exceptionOrNull()

        assertTrue(error is AudioConversionException)
        assertEquals(AudioConversionErrorKind.UNSUPPORTED_INPUT, (error as AudioConversionException).kind)
        assertFalse(targetFile().exists())
    }

    @Test
    fun `kodlayici yuklenemediginde sahte cikti uretilmez`() = runTest {
        val encoder = FakeMp3Encoder(isAvailable = false)
        val pipeline = AudioConversionPipeline(FakePcmDecoder(), encoder)

        val error = runCatching {
            pipeline.convert(sourceFile(), targetFile(), mp3Settings)
        }.exceptionOrNull()

        assertTrue(error is AudioConversionException)
        assertEquals(
            AudioConversionErrorKind.ENCODER_UNAVAILABLE,
            (error as AudioConversionException).kind,
        )
        assertEquals(0, encoder.openCalls)
        assertFalse(targetFile().exists())
        assertFalse(pipeline.isEncoderAvailable)
    }

    @Test
    fun `bozuk veya desteklenmeyen kaynak aciklayici hatayla durur`() = runTest {
        val decoder = FakePcmDecoder(
            failWith = AudioConversionException(
                message = "Dosyada ses izi bulunamadı.",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            ),
        )
        val pipeline = AudioConversionPipeline(decoder, FakeMp3Encoder())

        val error = runCatching {
            pipeline.convert(sourceFile(), targetFile(), mp3Settings)
        }.exceptionOrNull()

        assertTrue(error is AudioConversionException)
        assertEquals(
            AudioConversionErrorKind.UNSUPPORTED_INPUT,
            (error as AudioConversionException).kind,
        )
        assertNotNull(error?.message)
        assertFalse(targetFile().exists())
    }

    @Test
    fun `taninmayan dosya bicimi reddedilir`() = runTest {
        val source = tempFolder.newFile("bozuk.bin").apply {
            writeBytes("bu bir ses dosyasi degil".toByteArray())
        }
        val pipeline = AudioConversionPipeline(FakePcmDecoder(), FakeMp3Encoder())

        val error = runCatching {
            pipeline.convert(source, targetFile(), mp3Settings)
        }.exceptionOrNull()

        assertTrue(error is AudioConversionException)
        assertEquals(
            AudioConversionErrorKind.UNSUPPORTED_INPUT,
            (error as AudioConversionException).kind,
        )
    }

    @Test
    fun `kodlama hatasinda yarim dosya silinir`() = runTest {
        val encoder = FakeMp3Encoder(failOnEncodeCall = 2)
        val pipeline = AudioConversionPipeline(FakePcmDecoder(), encoder)

        val error = runCatching {
            pipeline.convert(sourceFile(), targetFile(), mp3Settings)
        }.exceptionOrNull()

        assertTrue(error is AudioConversionException)
        assertEquals(
            AudioConversionErrorKind.ENCODER_FAILED,
            (error as AudioConversionException).kind,
        )
        assertFalse(targetFile().exists())
        assertTrue("Oturum kapatılmalı", encoder.closed)
    }

    @Test
    fun `iptal edilen donusumde yarim dosya silinir`() = runTest {
        val source = sourceFile()
        val target = targetFile()
        val parentJob = Job()
        val scope = CoroutineScope(coroutineContext + parentJob)
        val decoder = FakePcmDecoder(
            chunkCount = 8,
            onChunkIndex = { index -> if (index == 3) parentJob.cancel() },
        )
        val pipeline = AudioConversionPipeline(decoder, FakeMp3Encoder())

        val deferred = scope.async { pipeline.convert(source, target, mp3Settings) }
        val error = runCatching { deferred.await() }.exceptionOrNull()

        assertTrue("İptal CancellationException olarak yayılmalı", error is CancellationException)
        assertFalse(target.exists())
    }

    @Test
    fun `ilerleme gercek sureye gore artar ve 100 ile biter`() = runTest {
        val progressValues = mutableListOf<Int>()
        val pipeline = AudioConversionPipeline(FakePcmDecoder(chunkCount = 5), FakeMp3Encoder())

        pipeline.convert(sourceFile(), targetFile(), mp3Settings) { value -> progressValues += value }

        assertTrue(progressValues.isNotEmpty())
        assertEquals(100, progressValues.last())
        assertEquals("İlerleme tek yönlü artmalı", progressValues.sorted(), progressValues)
        assertTrue(progressValues.any { it in 1..99 })
    }

    @Test
    fun `normalizasyon acikken ses seviyesi yukseltilir`() = runTest {
        val encoder = FakeMp3Encoder()
        val pipeline = AudioConversionPipeline(
            decoder = FakePcmDecoder(peak = 8_000),
            encoder = encoder,
        )

        val result = pipeline.convert(
            sourceFile(),
            targetFile(),
            mp3Settings.copy(normalizeVolume = true),
        )

        assertTrue("Kazanç 1.0'dan büyük olmalı", result.normalizationGain > 1.0f)
        assertTrue("Örnekler yükseltilmeli", encoder.maxAbsSample > 8_000)
        assertTrue("Kırpma olmamalı", encoder.maxAbsSample <= Short.MAX_VALUE.toInt())
    }

    @Test
    fun `buyuk dosyada bellek sabit kalir cikti tamponu buyumez`() = runTest {
        val encoder = FakeMp3Encoder(bytesPerEncode = 4_000)
        val decoder = FakePcmDecoder(chunkCount = 500, framesPerChunk = 8_192)
        val pipeline = AudioConversionPipeline(decoder, encoder)

        val result = pipeline.convert(sourceFile(), targetFile("buyuk.mp3"), mp3Settings)

        // 500 parça × 8192 çerçeve × 2 kanal = 8.192.000 örnek işlendi.
        assertEquals(500L * 8_192L * 2L, encoder.totalSamplesEncoded)
        assertEquals(500, encoder.encodeCalls)
        // Çıktı tamponu parça başına sabittir; dosya boyutuyla büyümez.
        assertTrue(
            "Çıktı tamponu sınırlı olmalı (gerçek: ${encoder.maxOutBufferSize})",
            encoder.maxOutBufferSize <= 64 * 1024,
        )
        assertTrue(result.file.length() > 500L * 4_000L)
    }

    @Test
    fun `48 kHz uzeri kaynak yeniden orneklenir`() = runTest {
        val encoder = FakeMp3Encoder()
        val pipeline = AudioConversionPipeline(
            decoder = FakePcmDecoder(sampleRateHz = 96_000, channels = 1, chunkCount = 3),
            encoder = encoder,
        )

        pipeline.convert(sourceFile(), targetFile(), mp3Settings)

        assertEquals(48_000, encoder.configs.single().inputSampleRateHz)
        assertEquals(1, encoder.configs.single().channels)
        assertEquals(3, encoder.encodeCalls)
    }

    @Test
    fun `cok kanalli kaynak stereoya indirgenir`() = runTest {
        val encoder = FakeMp3Encoder()
        val pipeline = AudioConversionPipeline(
            decoder = FakePcmDecoder(channels = 6),
            encoder = encoder,
        )

        pipeline.convert(sourceFile(), targetFile(), mp3Settings)

        assertEquals(2, encoder.configs.single().channels)
        assertEquals(4L * 1_024L * 2L, encoder.totalSamplesEncoded)
    }
}
