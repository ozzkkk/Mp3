package com.ozzkkk.mp3topluindirici.data.convert

import java.io.File

/** Çözücünün bildirdiği PCM biçimi. */
data class PcmFormat(
    val sampleRateHz: Int,
    val channels: Int,
    /** Kaynak süresi (µs); bilinmiyorsa 0. */
    val durationUs: Long,
)

/**
 * Çözücüden gelen PCM parçası.
 *
 * [samples] yeniden kullanılmayan bir tampondur ve en fazla [sampleCount] geçerli örnek içerir
 * (interleaved). Parça boyutu çözücü tamponuyla sınırlıdır → bellek kullanımı sabittir.
 */
data class PcmChunk(
    val positionUs: Long,
    val samples: ShortArray,
    val sampleCount: Int,
    val channels: Int,
) {
    val frameCount: Int get() = if (channels > 0) sampleCount / channels else 0
}

/** Ses dosyasını PCM'e çözen bileşen (test edilebilirlik için arayüz). */
interface PcmDecoder {
    /**
     * [source] dosyasını çözer.
     *
     * Geri çağrılar `suspend`'dir: çağıran taraf her parçada iptal kontrolü yapabilir ve ilerleme
     * bildirebilir. Çözme işi çağıranın bağlamında (IO) yürür.
     *
     * @throws AudioConversionException dosya desteklenmiyorsa veya çözme başarısızsa.
     */
    suspend fun decode(
        source: File,
        onFormat: suspend (PcmFormat) -> Unit,
        onChunk: suspend (PcmChunk) -> Unit,
    )
}
