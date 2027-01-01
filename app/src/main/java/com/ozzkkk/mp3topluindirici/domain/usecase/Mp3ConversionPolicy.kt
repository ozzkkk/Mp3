package com.ozzkkk.mp3topluindirici.domain.usecase

import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings

/** `AudioSettings` değerlerinden türetilen somut MP3 kodlama hedefi. */
data class Mp3ConversionTarget(
    val bitrateKbps: Int,
    val sampleRateHz: Int = 44_100,
    /** LAME kalite ayarı (2 = yüksek kalite). */
    val quality: Int = 2,
)

/**
 * Ayarlar → dönüştürme politikası.
 *
 * Kullanıcı MP3 dışında bir çıktı biçimi seçtiyse dönüştürme **yapılmaz** (ses özgün biçiminde
 * saklanır). Bu, ayarların motora bağlandığı tek noktadır.
 */
fun AudioSettings.mp3ConversionTarget(): Mp3ConversionTarget? {
    if (outputFormat != AudioFormat.MP3) return null
    return Mp3ConversionTarget(bitrateKbps = quality.bitrateKbps)
}

/** Kaynak zaten MP3 ise yeniden kodlama yapılmaz (kalite kaybını önlemek için). */
fun AudioSettings.requiresReEncoding(inputIsMp3: Boolean): Boolean =
    mp3ConversionTarget() != null && !inputIsMp3
