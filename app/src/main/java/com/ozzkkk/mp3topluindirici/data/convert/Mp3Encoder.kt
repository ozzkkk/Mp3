package com.ozzkkk.mp3topluindirici.data.convert

import java.io.Closeable

/** Dönüştürme hatalarının türü; kullanıcıya gösterilen mesajdan bağımsız sınıflandırma. */
enum class AudioConversionErrorKind {
    /** Kaynak biçim desteklenmiyor veya dosya bozuk. */
    UNSUPPORTED_INPUT,
    DECODER_INIT_FAILED,
    DECODER_FAILED,
    /** Native LAME kütüphanesi bu derlemede/cihazda yüklenemedi. */
    ENCODER_UNAVAILABLE,
    ENCODER_INIT_FAILED,
    ENCODER_FAILED,
    OUTPUT_ERROR,
}

/** Dönüştürme sırasında oluşan hata (Türkçe kullanıcı mesajı taşır). */
class AudioConversionException(
    message: String,
    val kind: AudioConversionErrorKind,
    cause: Throwable? = null,
) : Exception(message, cause)

/** MP3 kodlayıcı yapılandırması; `AudioSettings` değerlerinden türetilir. */
data class Mp3EncoderConfig(
    val inputSampleRateHz: Int,
    val channels: Int,
    val bitrateKbps: Int,
    /** LAME kalite ayarı (0 = en yavaş/en iyi, 9 = en hızlı). 2 önerilir. */
    val quality: Int = 2,
)

/** MP3 kodlayıcı sözleşmesi (test edilebilirlik için arayüz; gerçek uygulama LAME/JNI). */
interface Mp3Encoder {
    /** Native kütüphane gerçekten yüklendi mi? `false` ise dönüştürme başlatılmaz. */
    val isAvailable: Boolean

    /** Tanılama amaçlı kodlayıcı sürümü (ör. "3.100"); yüklenemediyse `null`. */
    val version: String?

    /** Yeni bir kodlama oturumu açar; başarısızsa [AudioConversionException] fırlatır. */
    fun open(config: Mp3EncoderConfig): Mp3EncodeSession
}

/**
 * Akış tabanlı kodlama oturumu.
 *
 * Bellek kullanımı sabittir: PCM parçası çağıran tarafından verilir, çıktı **yeniden kullanılan**
 * tampona yazılır; oturum kendi içinde birikimli veri tutmaz.
 */
interface Mp3EncodeSession : Closeable {
    /**
     * [pcm] içindeki [count] adet interleaved kısa (short) örneği kodlar ve [out] tamponuna yazar.
     * Dönen değer yazılan bayt sayısıdır; negatif değer hata anlamına gelir.
     */
    fun encode(pcm: ShortArray, count: Int, out: ByteArray): Int

    /** Kodlayıcıda kalan çerçeveleri boşaltır; dönen değer yazılan bayt sayısıdır. */
    fun flush(out: ByteArray): Int
}
