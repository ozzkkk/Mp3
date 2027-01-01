package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.repository.DownloadsRepository
import com.ozzkkk.mp3topluindirici.data.repository.LocalAudioRepository
import com.ozzkkk.mp3topluindirici.domain.model.DownloadedAudio
import com.ozzkkk.mp3topluindirici.domain.model.LocalAudioFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Yerel ses dosyaları ekranı için geçici görünüm modeli (dosya taraması sonraki aşamada). */
class LocalAudioViewModel(repository: LocalAudioRepository) : ViewModel() {
    val files: StateFlow<List<LocalAudioFile>> = repository.observeFiles()
}

/**
 * İndirilenler ekranı: cihaz kitaplığındaki **gerçek** dosyalar listelenir.
 * Liste MediaStore'dan okunur; ekran açıldığında ve değişikliklerde yenilenir.
 */
class DownloadsViewModel(
    private val repository: DownloadsRepository,
) : ViewModel() {

    val downloads: StateFlow<List<DownloadedAudio>> = repository.observeDownloads()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    init {
        refresh()
    }

    /** Kitaplığı yeniden okur (gerçek MediaStore sorgusu). */
    fun refresh() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            runCatching { repository.refresh() }
            _isRefreshing.value = false
        }
    }
}
