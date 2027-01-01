package com.ozzkkk.mp3topluindirici.data.convert

import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import com.ozzkkk.mp3topluindirici.domain.usecase.Mp3ConversionTarget
import com.ozzkkk.mp3topluindirici.domain.usecase.mp3ConversionTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.coroutines.cancellation.CancellationException

/** Başarılı dönüştürmenin sonucu (yalnızca gerçek değerler). */
data class AudioConversionResult(
    val file: File,
    val inputFormat: AudioFileFormat,
    val outputFormat: AudioFileFormat,
    /** `false` ise kaynak zaten MP3'tü ve yalnızca kopyalandı. */
    val converted: Boolean,
    val durationMillis: Long,
    val bitrateKbps: Int,
    /** Uygulanan normalizasyon kazancı (1.0 = değişiklik yok). */
    val normalizationGain: Float,
)

/**
 * Ses dosyasını MP3'e dönüştüren akış tabanlı hat.
 *
 * Adımlar: `MediaExtractor`/`MediaCodec` ile PCM → (gerekirse kanal indirgeme + 48 kHz'e yeniden
 * örnekleme) → isteğe bağlı tepe（peak）normalizasyonu → LAME ile MP3 → ID3v2.3 etiketleri.
 *
 * Bellek kullanımı dosya boyutundan bağımsızdır: çözücü parçaları işlenir, çıktı yeniden kullanılan
 * tamponlarla akıtılır. İptalde yarım kalan hedef dosya silinir.
 */
class AudioConversionPipeline(
    private val decoder: PcmDecoder,
    private val encoder: Mp3Encoder,
    private val metadataReader: AudioMetadataReader = NoAudioMetadataReader,
    private val chunkFrameCount: Int = DEFAULT_CHUNK_FRAMES,
) {

    /** Native kodlayıcı gerçekten kullanılabilir mi? (Ayarlar ekranı ve testler için.) */
    val isEncoderAvailable: Boolean get() = encoder.isAvailable

    val encoderVersion: String? get() = encoder.version

    /**
     * [source] dosyasını [settings] değerlerine göre [target] dosyasına dönüştürür.
     *
     * @param onProgress 0–100 arası gerçek ilerleme (kaynak süresi bilinmiyorsa yalnızca 100 bildirilir).
     * @throws AudioConversionException kaynak desteklenmiyorsa, kodlayıcı yoksa veya yazma başarısızsa.
     * @throws CancellationException işlem iptal edilirse (hedef dosya silinir).
     */
    suspend fun convert(
        source: File,
        target: File,
        settings: AudioSettings,
        onProgress: suspend (Int) -> Unit = {},
    ): AudioConversionResult = withContext(Dispatchers.IO) {
        convertInternal(source, target, settings, onProgress)
    }

    private suspend fun convertInternal(
        source: File,
        target: File,
        settings: AudioSettings,
        onProgress: suspend (Int) -> Unit,
    ): AudioConversionResult {
        val conversionTarget = settings.mp3ConversionTarget() ?: throw AudioConversionException(
            message = "Çıkış biçimi MP3 seçili değil (${settings.outputFormat.label}); dönüştürme yapılmadı.",
            kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
        )

        val inputFormat = detectFormat(source)
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw AudioConversionException(
                message = "Dönüştürme klasörü oluşturulamadı: ${parent.absolutePath}",
                kind = AudioConversionErrorKind.OUTPUT_ERROR,
            )
        }

        // Kaynak zaten MP3: yeniden kodlama kaliteyi düşürür → bayt kopyalama (etiketler korunur).
        if (inputFormat == AudioFileFormat.MP3) {
            return copyThrough(source, target, conversionTarget, onProgress)
        }

        if (!encoder.isAvailable) {
            throw AudioConversionException(
                message = "MP3 kodlayıcı (LAME) bu derlemede yüklenemedi. Dosya dönüştürülmedi.",
                kind = AudioConversionErrorKind.ENCODER_UNAVAILABLE,
            )
        }

        val metadata = metadataReader.read(source).withFallbackTitle(source.nameWithoutExtension)
        val gain = if (settings.normalizeVolume) measureNormalizationGain(source) else 1.0f

        var bytesWritten = 0L
        var durationUs = 0L

        try {
            BufferedOutputStream(FileOutputStream(target), OUTPUT_BUFFER_SIZE).use { output ->
                Id3TagWriter.write(output, metadata)
                var session: Mp3EncodeSession? = null
                var outputBuffer = ByteArray(0)
                var targetChannels = 2
                var resampler: StreamingResampler? = null
                var lastProgress = -1

                try {
                    decoder.decode(
                        source,
                        { format ->
                            // Biçim bildirimi birden çok kez gelebilir; oturum yalnızca bir kez açılır.
                            if (session != null) return@decode
                            targetChannels = if (format.channels >= 2) 2 else 1
                            durationUs = format.durationUs
                            val inputRate = if (format.sampleRateHz > LameMp3Encoder.MAX_INPUT_SAMPLE_RATE_HZ) {
                                resampler = StreamingResampler(
                                    channels = targetChannels,
                                    inputRateHz = format.sampleRateHz,
                                    outputRateHz = LameMp3Encoder.MAX_INPUT_SAMPLE_RATE_HZ,
                                )
                                LameMp3Encoder.MAX_INPUT_SAMPLE_RATE_HZ
                            } else {
                                format.sampleRateHz
                            }
                            session = encoder.open(
                                Mp3EncoderConfig(
                                    inputSampleRateHz = inputRate,
                                    channels = targetChannels,
                                    bitrateKbps = conversionTarget.bitrateKbps,
                                    quality = conversionTarget.quality,
                                ),
                            )
                            outputBuffer = ByteArray(chunkOutputCapacity())
                        },
                        { chunk ->
                            currentCoroutineContext().ensureActive()
                            val activeSession = session ?: return@decode
                            var pcm = PcmAudio.toChannels(
                                pcm = chunk.samples,
                                frameCount = chunk.frameCount,
                                sourceChannels = chunk.channels,
                                targetChannels = targetChannels,
                            )
                            var frames = if (pcm === chunk.samples) chunk.frameCount else pcm.size / targetChannels

                            resampler?.let { activeResampler ->
                                pcm = activeResampler.process(pcm, frames)
                                frames = pcm.size / targetChannels
                            }

                            if (gain != 1.0f) applyGain(pcm, gain)

                            if (pcm.isEmpty()) return@decode
                            val needed = chunkOutputCapacityFor(pcm.size)
                            if (outputBuffer.size < needed) {
                                outputBuffer = ByteArray(needed)
                            }
                            val written = activeSession.encode(pcm, pcm.size, outputBuffer)
                            if (written > 0) {
                                output.write(outputBuffer, 0, written)
                                bytesWritten += written
                            }

                            val progress = progressFor(chunk.positionUs, durationUs)
                            if (progress != null && progress != lastProgress) {
                                lastProgress = progress
                                onProgress(MEASURE_PROGRESS_MAX + progress * (100 - MEASURE_PROGRESS_MAX) / 100)
                            }
                        },
                    )

                    val activeSession = session ?: throw AudioConversionException(
                        message = "Ses biçimi okunamadı; dönüştürme yapılamadı (${source.name}).",
                        kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
                    )
                    if (outputBuffer.size < chunkOutputCapacity()) {
                        outputBuffer = ByteArray(chunkOutputCapacity())
                    }
                    val tail = activeSession.flush(outputBuffer)
                    if (tail > 0) {
                        output.write(outputBuffer, 0, tail)
                        bytesWritten += tail
                    }
                } finally {
                    runCatching { session?.close() }
                }
            }
        } catch (cancellation: CancellationException) {
            target.delete()
            throw cancellation
        } catch (error: AudioConversionException) {
            target.delete()
            throw error
        } catch (error: Exception) {
            target.delete()
            throw AudioConversionException(
                message = "MP3 dönüştürme başarısız oldu: ${error.message ?: error.javaClass.simpleName}",
                kind = AudioConversionErrorKind.OUTPUT_ERROR,
                cause = error,
            )
        }

        if (bytesWritten <= 0L) {
            target.delete()
            throw AudioConversionException(
                message = "Dönüştürme sonucu boş; dosya kaydedilmedi.",
                kind = AudioConversionErrorKind.ENCODER_FAILED,
            )
        }

        onProgress(100)
        return AudioConversionResult(
            file = target,
            inputFormat = inputFormat,
            outputFormat = AudioFileFormat.MP3,
            converted = true,
            durationMillis = durationUs / 1_000L,
            bitrateKbps = conversionTarget.bitrateKbps,
            normalizationGain = gain,
        )
    }

    private suspend fun copyThrough(
        source: File,
        target: File,
        conversionTarget: Mp3ConversionTarget,
        onProgress: suspend (Int) -> Unit,
    ): AudioConversionResult {
        val totalBytes = source.length().coerceAtLeast(1L)
        var copied = 0L
        var lastProgress = -1
        try {
            source.inputStream().use { input ->
                BufferedOutputStream(FileOutputStream(target), OUTPUT_BUFFER_SIZE).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        val progress = ((copied * 100) / totalBytes).toInt().coerceIn(0, 99)
                        if (progress != lastProgress) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            target.delete()
            throw cancellation
        } catch (error: Exception) {
            target.delete()
            throw AudioConversionException(
                message = "Dosya kopyalanamadı: ${error.message ?: error.javaClass.simpleName}",
                kind = AudioConversionErrorKind.OUTPUT_ERROR,
                cause = error,
            )
        }

        if (copied <= 0L) {
            target.delete()
            throw AudioConversionException(
                message = "Kaynak dosya boş; kopyalama yapılmadı.",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )
        }

        onProgress(100)
        return AudioConversionResult(
            file = target,
            inputFormat = AudioFileFormat.MP3,
            outputFormat = AudioFileFormat.MP3,
            converted = false,
            durationMillis = 0L,
            bitrateKbps = conversionTarget.bitrateKbps,
            normalizationGain = 1.0f,
        )
    }

    /**
     * Tepe (peak) tabanlı normalizasyon kazancı: −1 dBFS hedefi, en fazla +6 dB.
     * Kaynak zaten yüksekse kazanç 1.0 döner (ses bozulmaz).
     */
    private suspend fun measureNormalizationGain(source: File): Float {
        var peak = 0
        try {
            decoder.decode(source, {}, { chunk ->
                currentCoroutineContext().ensureActive()
                var index = 0
                while (index < chunk.sampleCount) {
                    val value = kotlin.math.abs(chunk.samples[index].toInt())
                    if (value > peak) peak = value
                    index++
                }
            })
        } catch (error: AudioConversionException) {
            throw error
        } catch (error: Exception) {
            throw AudioConversionException(
                message = "Ses düzeyi ölçülemedi: ${error.message ?: error.javaClass.simpleName}",
                kind = AudioConversionErrorKind.DECODER_FAILED,
                cause = error,
            )
        }

        if (peak <= 0) return 1.0f
        val targetPeak = 0.891f * Short.MAX_VALUE // ≈ −1 dBFS
        val gain = targetPeak / peak.toFloat()
        return gain.coerceIn(1.0f, MAX_NORMALIZATION_GAIN)
    }

    private fun applyGain(pcm: ShortArray, gain: Float) {
        for (index in pcm.indices) {
            val value = (pcm[index] * gain).toInt()
            pcm[index] = PcmAudio.clamp(value)
        }
    }

    private fun progressFor(positionUs: Long, durationUs: Long): Int? {
        if (durationUs <= 0L) return null
        return ((positionUs * 100) / durationUs).toInt().coerceIn(0, 100)
    }

    private fun chunkOutputCapacity(): Int =
        LameMp3Encoder.maxOutputBytes(chunkFrameCount).coerceAtLeast(MIN_OUTPUT_CAPACITY)

    /**
     * LAME mono için de stereo için de en kötü durumda `1.25 × örnek + 7200` bayt üretir;
     * güvenli üst sınır olarak örnek sayısının tamamı kullanılır (bellek yine sabittir).
     */
    private fun chunkOutputCapacityFor(sampleCount: Int): Int =
        LameMp3Encoder.maxOutputBytes(sampleCount + 1).coerceAtLeast(MIN_OUTPUT_CAPACITY)

    private fun detectFormat(source: File): AudioFileFormat {
        val header = ByteArray(12)
        val read = try {
            source.inputStream().use { input: InputStream -> input.read(header) }
        } catch (error: Exception) {
            throw AudioConversionException(
                message = "Dosya okunamadı: ${source.name}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
                cause = error,
            )
        }
        if (read < 4) {
            throw AudioConversionException(
                message = "Dosya çok küçük veya boş; ses içermiyor olabilir: ${source.name}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )
        }
        return AudioFileFormat.fromMagicBytes(header, read)
            ?: AudioFileFormat.fromUrl(source.name)
            ?: throw AudioConversionException(
                message = "Desteklenmeyen ses biçimi: ${source.name}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )
    }

    companion object {
        /** Kodlama parçası: 8192 çerçeve ≈ 186 ms (44.1 kHz) — sabit bellek. */
        const val DEFAULT_CHUNK_FRAMES = 8_192

        private const val OUTPUT_BUFFER_SIZE = 64 * 1024
        private const val COPY_BUFFER_SIZE = 32 * 1024
        private const val MIN_OUTPUT_CAPACITY = 8 * 1024
        private const val MEASURE_PROGRESS_MAX = 25
        private const val MAX_NORMALIZATION_GAIN = 2.0f
    }
}
