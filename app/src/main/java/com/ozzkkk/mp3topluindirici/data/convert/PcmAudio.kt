package com.ozzkkk.mp3topluindirici.data.convert

/**
 * PCM yardımcıları: kanal indirgeme ve akış tabanlı yeniden örnekleme.
 *
 * Tüm işlemler parça (chunk) bazlıdır; dosyanın tamamı belleğe alınmaz.
 */
object PcmAudio {

    /**
     * Kanalları [targetChannels] (1 veya 2) kanala indirger/dönüştürür.
     *
     * - 1 → 1: aynen kopyalanır.
     * - 1 → 2: aynı örnek iki kanala yazılır.
     * - 2 → 2: aynen kopyalanır.
     * - n → 2 (>2 kanal, ör. 5.1): ön sol/ön sağ ağırlıklı indirme yapılır
     *   (L, R, C, LFE, Ls, Rs sırası varsayılır).
     */
    fun toChannels(
        pcm: ShortArray,
        frameCount: Int,
        sourceChannels: Int,
        targetChannels: Int,
    ): ShortArray {
        if (sourceChannels == targetChannels) return pcm
        if (frameCount <= 0 || sourceChannels <= 0) return ShortArray(0)

        return when {
            sourceChannels == 1 && targetChannels == 2 -> {
                val out = ShortArray(frameCount * 2)
                for (frame in 0 until frameCount) {
                    val sample = pcm[frame]
                    out[frame * 2] = sample
                    out[frame * 2 + 1] = sample
                }
                out
            }
            targetChannels == 2 -> {
                val out = ShortArray(frameCount * 2)
                for (frame in 0 until frameCount) {
                    val base = frame * sourceChannels
                    val left = pcm.getOrElse(base) { 0 }.toInt()
                    val right = pcm.getOrElse(base + 1) { left.toShort() }.toInt()
                    val center = if (sourceChannels >= 3) pcm.getOrElse(base + 2) { 0 }.toInt() else 0
                    // Ön kanallar baskın; merkez kanal %50 katkı ile eklenir.
                    out[frame * 2] = clamp(left + center / 2)
                    out[frame * 2 + 1] = clamp(right + center / 2)
                }
                out
            }
            else -> {
                // n → 1: tüm kanalların ortalaması.
                val out = ShortArray(frameCount)
                for (frame in 0 until frameCount) {
                    var sum = 0L
                    for (channel in 0 until sourceChannels) {
                        sum += pcm.getOrElse(frame * sourceChannels + channel) { 0 }
                    }
                    out[frame] = (sum / sourceChannels).toInt().coerceIn(SHORT_MIN, SHORT_MAX).toShort()
                }
                out
            }
        }
    }

    internal fun clamp(value: Int): Short = value.coerceIn(SHORT_MIN, SHORT_MAX).toShort()

    internal const val SHORT_MAX = Short.MAX_VALUE.toInt()
    internal const val SHORT_MIN = Short.MIN_VALUE.toInt()
}

/**
 * Akış tabanlı doğrusal (linear) yeniden örnekleyici.
 *
 * Yalnızca LAME'in kabul ettiği üst sınırı (48 kHz) aşan kaynaklar için kullanılır.
 * Parçalar arasında son çerçeve ve kesirli konum taşınır; parça sınırlarında kopukluk oluşmaz.
 */
class StreamingResampler(
    private val channels: Int,
    private val inputRateHz: Int,
    private val outputRateHz: Int,
) {
    private val step = inputRateHz.toDouble() / outputRateHz.toDouble()

    /** Henüz çıkışa dönüştürülmemiş çerçeveler (kanal bazlı interleaved). */
    private var pending: ShortArray = ShortArray(0)
    private var pendingFrames = 0

    /** Bir sonraki çıkış örneğinin [pending] içindeki kesirli konumu. */
    private var phase = 0.0

    init {
        require(channels in 1..2) { "Yeniden örnekleme yalnızca mono/stereo için desteklenir." }
        require(inputRateHz > 0 && outputRateHz > 0) { "Örnekleme oranı pozitif olmalıdır." }
        require(inputRateHz != outputRateHz) { "Giriş ve çıkış örnekleme oranı aynı." }
    }

    /**
     * [frames] adet çerçeve içeren PCM parçasını yeniden örnekler.
     * Dönen dizi, çıkış örnekleme oranındaki interleaved örnekleri içerir.
     */
    fun process(pcm: ShortArray, frames: Int): ShortArray {
        if (frames <= 0) return ShortArray(0)

        val combined = ShortArray((pendingFrames + frames) * channels)
        pending.copyInto(combined, 0, 0, pendingFrames * channels)
        pcm.copyInto(combined, pendingFrames * channels, 0, frames * channels)
        val totalFrames = pendingFrames + frames

        val out = ArrayList<Short>(totalFrames * channels)
        var position = phase
        while (position < totalFrames - 1) {
            val index = position.toInt().coerceAtMost(totalFrames - 2)
            val fraction = position - index
            for (channel in 0 until channels) {
                val current = combined[index * channels + channel].toDouble()
                val next = combined[(index + 1) * channels + channel].toDouble()
                out.add(PcmAudio.clamp((current + (next - current) * fraction).toInt()))
            }
            position += step
        }

        val keepFrom = position.toInt().coerceIn(0, totalFrames - 1)
        pendingFrames = totalFrames - keepFrom
        val kept = ShortArray(pendingFrames * channels)
        combined.copyInto(kept, 0, keepFrom * channels, totalFrames * channels)
        pending = kept
        phase = position - keepFrom

        val result = ShortArray(out.size)
        for (index in result.indices) result[index] = out[index]
        return result
    }

    /** Kodlama sonunda elde kalan çerçeve sayısı (tanılama amaçlı). */
    fun pendingFrameCount(): Int = pendingFrames
}
