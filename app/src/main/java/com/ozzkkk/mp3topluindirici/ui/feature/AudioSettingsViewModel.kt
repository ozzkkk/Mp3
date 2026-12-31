package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.repository.AudioSettingsRepository
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.domain.model.AudioSettings
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AudioSettingsViewModel(
    private val repository: AudioSettingsRepository,
) : ViewModel() {
    val settings: StateFlow<AudioSettings> = repository.observeSettings()

    fun setFormat(format: AudioFormat) = update { it.copy(outputFormat = format) }
    fun setQuality(quality: AudioQuality) = update { it.copy(quality = quality) }
    fun setNormalize(enabled: Boolean) = update { it.copy(normalizeVolume = enabled) }
    fun setOverwrite(enabled: Boolean) = update { it.copy(overwriteExisting = enabled) }

    private fun update(transform: (AudioSettings) -> AudioSettings) {
        viewModelScope.launch { repository.updateSettings(transform) }
    }
}
