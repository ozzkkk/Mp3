package com.ozzkkk.mp3topluindirici.data.convert

/**
 * LAME 3.100 JNI köprüsü.
 *
 * Kütüphane (`libmp3lame_jni.so`) yalnızca Android derlemesinde bulunur; JVM birim testlerinde
 * yüklenemez ve [isLoaded] `false` olur. Bu durumda kodlama **başlatılmaz** (sahte çıktı üretilmez).
 */
internal object LameNativeBridge {

    private val loadResult: Result<Unit> = runCatching { System.loadLibrary("mp3lame_jni") }

    val isLoaded: Boolean = loadResult.isSuccess

    /** Yükleme başarısızsa hata açıklaması (tanılama için; kullanıcıya gösterilmez). */
    val loadFailureMessage: String? = loadResult.exceptionOrNull()?.message

    external fun nativeVersion(): String

    external fun nativeMaxOutputBytes(samplesPerChannel: Int): Int

    external fun nativeCreate(
        inSampleRate: Int,
        outSampleRate: Int,
        channels: Int,
        bitrateKbps: Int,
        quality: Int,
    ): Long

    external fun nativeEncode(
        handle: Long,
        pcm: ShortArray,
        offset: Int,
        length: Int,
        out: ByteArray,
        outOffset: Int,
    ): Int

    external fun nativeFlush(handle: Long, out: ByteArray): Int

    external fun nativeClose(handle: Long)
}

/** LAME (libmp3lame) tabanlı MP3 kodlayıcı. */
class LameMp3Encoder : Mp3Encoder {

    override val isAvailable: Boolean
        get() = LameNativeBridge.isLoaded

    override val version: String?
        get() = if (isAvailable) {
            runCatching { LameNativeBridge.nativeVersion() }.getOrNull()
        } else {
            null
        }

    override fun open(config: Mp3EncoderConfig): Mp3EncodeSession {
        if (!isAvailable) {
            throw AudioConversionException(
                message = "MP3 kodlayıcı (LAME) bu derlemede yüklenemedi. " +
                    "Dönüştürme yapılmadı; dosya özgün biçiminde kaydedilebilir.",
                kind = AudioConversionErrorKind.ENCODER_UNAVAILABLE,
            )
        }
        if (config.channels !in 1..2) {
            throw AudioConversionException(
                message = "MP3 kodlayıcı yalnızca mono veya stereo sesi destekler.",
                kind = AudioConversionErrorKind.ENCODER_INIT_FAILED,
            )
        }
        val handle = LameNativeBridge.nativeCreate(
            config.inputSampleRateHz,
            /* outSampleRate = */ OUTPUT_SAMPLE_RATE_HZ,
            config.channels,
            config.bitrateKbps,
            config.quality,
        )
        if (handle == 0L) {
            throw AudioConversionException(
                message = "MP3 kodlayıcı başlatılamadı (örnekleme: ${config.inputSampleRateHz} Hz, " +
                    "bit hızı: ${config.bitrateKbps} kbps).",
                kind = AudioConversionErrorKind.ENCODER_INIT_FAILED,
            )
        }
        return LameSession(handle)
    }

    private class LameSession(private var handle: Long) : Mp3EncodeSession {

        override fun encode(pcm: ShortArray, count: Int, out: ByteArray): Int {
            checkOpen()
            val written = LameNativeBridge.nativeEncode(handle, pcm, 0, count, out, 0)
            if (written < 0) {
                throw AudioConversionException(
                    message = "MP3 kodlama sırasında hata oluştu (kod: $written).",
                    kind = AudioConversionErrorKind.ENCODER_FAILED,
                )
            }
            return written
        }

        override fun flush(out: ByteArray): Int {
            checkOpen()
            val written = LameNativeBridge.nativeFlush(handle, out)
            if (written < 0) {
                throw AudioConversionException(
                    message = "MP3 kodlayıcı boşaltılamadı (kod: $written).",
                    kind = AudioConversionErrorKind.ENCODER_FAILED,
                )
            }
            return written
        }

        override fun close() {
            val open = handle
            handle = 0L
            if (open != 0L) {
                runCatching { LameNativeBridge.nativeClose(open) }
            }
        }

        private fun checkOpen() {
            if (handle == 0L) {
                throw AudioConversionException(
                    message = "MP3 kodlayıcı oturumu kapalı.",
                    kind = AudioConversionErrorKind.ENCODER_FAILED,
                )
            }
        }
    }

    companion object {
        /** LAME çıktısı için sabit örnekleme oranı; tüm MP3 oynatıcılarla uyumludur. */
        const val OUTPUT_SAMPLE_RATE_HZ = 44_100

        /** LAME 8–48 kHz arası girişi kabul eder; üstü yeniden örneklenir. */
        const val MAX_INPUT_SAMPLE_RATE_HZ = 48_000

        /** LAME'in bir PCM parçası için üretebileceği en kötü durum çıktı boyutu. */
        fun maxOutputBytes(samplesPerChannel: Int): Int =
            (samplesPerChannel * 1.25 + 7200.0).toInt()
    }
}
