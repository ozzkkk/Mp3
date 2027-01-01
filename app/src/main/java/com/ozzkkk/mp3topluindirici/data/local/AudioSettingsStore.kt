package com.ozzkkk.mp3topluindirici.data.local

import android.content.Context
import android.content.SharedPreferences
import com.ozzkkk.mp3topluindirici.data.repository.AudioSettingsRepository
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ses ayarlarının kalıcı deposu (SharedPreferences).
 *
 * Neden kalıcı: MP3 dönüştürme **arka planda** (WorkManager) çalışır. Süreç yeniden başlarsa
 * kullanıcının seçtiği biçim/kalite kaybolmamalı; aksi halde dönüştürme yanlış ayarla yapılırdı.
 * Okuma/yazma küçük ve senkron olduğu için ek iş parçacığı gerekmez.
 */
class PreferencesAudioSettingsRepository(
    private val preferences: SharedPreferences,
) : AudioSettingsRepository {

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
    )

    private val state = MutableStateFlow(read())

    override fun observeSettings(): StateFlow<AudioSettings> = state.asStateFlow()

    override suspend fun updateSettings(transform: (AudioSettings) -> AudioSettings) {
        val updated = transform(state.value)
        state.value = updated
        write(updated)
    }

    private fun read(): AudioSettings {
        val defaults = AudioSettings()
        return AudioSettings(
            outputFormat = preferences.getString(KEY_FORMAT, null)
                ?.let { name -> runCatching { AudioFormat.valueOf(name) }.getOrNull() }
                ?: defaults.outputFormat,
            quality = preferences.getString(KEY_QUALITY, null)
                ?.let { name -> runCatching { AudioQuality.valueOf(name) }.getOrNull() }
                ?: defaults.quality,
            normalizeVolume = preferences.getBoolean(KEY_NORMALIZE, defaults.normalizeVolume),
            overwriteExisting = preferences.getBoolean(KEY_OVERWRITE, defaults.overwriteExisting),
        )
    }

    private fun write(settings: AudioSettings) {
        preferences.edit()
            .putString(KEY_FORMAT, settings.outputFormat.name)
            .putString(KEY_QUALITY, settings.quality.name)
            .putBoolean(KEY_NORMALIZE, settings.normalizeVolume)
            .putBoolean(KEY_OVERWRITE, settings.overwriteExisting)
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "audio_settings"
        const val KEY_FORMAT = "output_format"
        const val KEY_QUALITY = "quality"
        const val KEY_NORMALIZE = "normalize_volume"
        const val KEY_OVERWRITE = "overwrite_existing"
    }
}
