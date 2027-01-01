package com.ozzkkk.mp3topluindirici.data.convert

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * `MediaExtractor` + `MediaCodec` ile ses çözücü.
 *
 * Desteklenen kaynaklar: cihazın yerleşik çözücülerinin tanıdığı biçimler (MP3, M4A/AAC, OGG/Opus,
 * WAV/PCM, FLAC…). PCM verisi parça parça iletilir; dosya hiçbir zaman belleğe alınmaz.
 */
class MediaCodecPcmDecoder : PcmDecoder {

    override suspend fun decode(
        source: File,
        onFormat: suspend (PcmFormat) -> Unit,
        onChunk: suspend (PcmChunk) -> Unit,
    ) {
        if (!source.isFile || !source.canRead()) {
            throw AudioConversionException(
                message = "Ses dosyası okunamadı: ${source.name}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )
        }

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            try {
                extractor.setDataSource(source.absolutePath)
            } catch (error: Exception) {
                throw AudioConversionException(
                    message = "Dosya ses olarak açılamadı (bozuk veya desteklenmeyen biçim): ${source.name}",
                    kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
                    cause = error,
                )
            }

            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index)
                    .getStringOrNull(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw AudioConversionException(
                message = "Dosyada ses izi bulunamadı: ${source.name}",
                kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
            )

            extractor.selectTrack(trackIndex)
            val trackFormat = extractor.getTrackFormat(trackIndex)
            val mime = trackFormat.getStringOrNull(MediaFormat.KEY_MIME)
                ?: throw AudioConversionException(
                    message = "Ses biçimi okunamadı: ${source.name}",
                    kind = AudioConversionErrorKind.UNSUPPORTED_INPUT,
                )

            // WAV/PCM: ayrı bir çözücü gerekmez, örnekler doğrudan extractor'dan okunur.
            if (mime == MIME_RAW_AUDIO) {
                decodeRawAudio(extractor, trackFormat, onFormat, onChunk)
                return
            }

            val created = try {
                MediaCodec.createDecoderByType(mime)
            } catch (error: Exception) {
                throw AudioConversionException(
                    message = "Bu ses biçimi cihazda çözülemiyor ($mime).",
                    kind = AudioConversionErrorKind.DECODER_INIT_FAILED,
                    cause = error,
                )
            }
            decoder = created

            try {
                created.configure(trackFormat, null, null, 0)
                created.start()
            } catch (error: Exception) {
                throw AudioConversionException(
                    message = "Ses çözücü başlatılamadı ($mime).",
                    kind = AudioConversionErrorKind.DECODER_INIT_FAILED,
                    cause = error,
                )
            }

            decodeWithCodec(extractor, created, trackFormat, onFormat, onChunk)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            extractor.release()
        }
    }

    private suspend fun decodeWithCodec(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        trackFormat: MediaFormat,
        onFormat: suspend (PcmFormat) -> Unit,
        onChunk: suspend (PcmChunk) -> Unit,
    ) {
        var sampleRate = trackFormat.getIntOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: 44_100
        var channels = trackFormat.getIntOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: 2
        val durationUs = trackFormat.getLongOrNull(MediaFormat.KEY_DURATION) ?: 0L
        var floatOutput = false
        var formatReported = false
        val bufferInfo = MediaCodec.BufferInfo()

        var inputDone = false
        var outputDone = false
        while (!outputDone) {
            if (!inputDone) {
                val inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (inputIndex >= 0) {
                    val inputBuffer = decoder.getInputBuffer(inputIndex)
                    if (inputBuffer == null) {
                        decoder.queueInputBuffer(inputIndex, 0, 0, 0, 0)
                    } else {
                        val size = extractor.readSampleData(inputBuffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outputIndex = try {
                decoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
            } catch (error: Exception) {
                throw AudioConversionException(
                    message = "Ses çözme sırasında hata oluştu (bozuk dosya olabilir).",
                    kind = AudioConversionErrorKind.DECODER_FAILED,
                    cause = error,
                )
            }

            when {
                outputIndex >= 0 -> {
                    // Biçim değişikliği bildirilmediyse iz biçimi ilk çıktıyla birlikte bildirilir.
                    if (!formatReported) {
                        onFormat(PcmFormat(sampleRate, channels, durationUs))
                        formatReported = true
                    }
                    val buffer = decoder.getOutputBuffer(outputIndex)
                    if (bufferInfo.size > 0 && buffer != null) {
                        buffer.position(bufferInfo.offset)
                        buffer.limit(bufferInfo.offset + bufferInfo.size)
                        val samples = if (floatOutput) readFloatSamples(buffer) else readShortSamples(buffer)
                        if (samples.isNotEmpty()) {
                            onChunk(
                                PcmChunk(
                                    positionUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L),
                                    samples = samples,
                                    sampleCount = samples.size,
                                    channels = channels,
                                ),
                            )
                        }
                    }
                    decoder.releaseOutputBuffer(outputIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                }

                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outputFormat = decoder.outputFormat
                    sampleRate = outputFormat.getIntOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: sampleRate
                    channels = outputFormat.getIntOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: channels
                    floatOutput = outputFormat.getIntOrNull(MediaFormat.KEY_PCM_ENCODING) ==
                        android.media.AudioFormat.ENCODING_PCM_FLOAT
                    onFormat(PcmFormat(sampleRate, channels, durationUs))
                    formatReported = true
                }
            }
        }
    }

    private suspend fun decodeRawAudio(
        extractor: MediaExtractor,
        trackFormat: MediaFormat,
        onFormat: suspend (PcmFormat) -> Unit,
        onChunk: suspend (PcmChunk) -> Unit,
    ) {
        val sampleRate = trackFormat.getIntOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: 44_100
        val channels = trackFormat.getIntOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: 2
        val durationUs = trackFormat.getLongOrNull(MediaFormat.KEY_DURATION) ?: 0L
        onFormat(PcmFormat(sampleRate, channels, durationUs))

        val maxInputSize = trackFormat.getIntOrNull(MediaFormat.KEY_MAX_INPUT_SIZE)
            ?.coerceAtLeast(4 * 1024) ?: DEFAULT_RAW_BUFFER_SIZE
        val buffer = ByteBuffer.allocateDirect(maxInputSize).order(ByteOrder.LITTLE_ENDIAN)

        while (true) {
            buffer.clear()
            val size = try {
                extractor.readSampleData(buffer, 0)
            } catch (error: Exception) {
                throw AudioConversionException(
                    message = "Ses verisi okunamadı (bozuk dosya olabilir).",
                    kind = AudioConversionErrorKind.DECODER_FAILED,
                    cause = error,
                )
            }
            if (size < 0) break
            val positionUs = extractor.sampleTime.coerceAtLeast(0L)
            buffer.position(0)
            buffer.limit(size)
            val samples = readShortSamples(buffer)
            if (samples.isNotEmpty()) {
                onChunk(PcmChunk(positionUs, samples, samples.size, channels))
            }
            extractor.advance()
        }
    }

    private fun readShortSamples(buffer: ByteBuffer): ShortArray {
        val shorts = ShortArray(buffer.remaining() / 2)
        buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return shorts
    }

    private fun readFloatSamples(buffer: ByteBuffer): ShortArray {
        val floats = FloatArray(buffer.remaining() / 4)
        buffer.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
        return ShortArray(floats.size) { index ->
            PcmAudio.clamp((floats[index] * 32_767f).toInt())
        }
    }

    private fun MediaFormat.getStringOrNull(key: String): String? =
        if (containsKey(key)) getString(key) else null

    private fun MediaFormat.getIntOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun MediaFormat.getLongOrNull(key: String): Long? =
        if (containsKey(key)) runCatching { getLong(key) }.getOrNull() else null

    private companion object {
        const val MIME_RAW_AUDIO = "audio/raw"
        const val TIMEOUT_US = 10_000L
        const val DEFAULT_RAW_BUFFER_SIZE = 64 * 1024
    }
}
