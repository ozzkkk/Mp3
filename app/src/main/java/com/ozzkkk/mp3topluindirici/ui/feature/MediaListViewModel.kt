package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import com.ozzkkk.mp3topluindirici.data.repository.DownloadsRepository
import com.ozzkkk.mp3topluindirici.data.repository.LocalAudioRepository
import com.ozzkkk.mp3topluindirici.domain.model.DownloadedAudio
import com.ozzkkk.mp3topluindirici.domain.model.LocalAudioFile
import kotlinx.coroutines.flow.StateFlow

/** Yerel ses dosyaları ekranı için geçici görünüm modeli (dosya taraması sonraki aşamada). */
class LocalAudioViewModel(repository: LocalAudioRepository) : ViewModel() {
    val files: StateFlow<List<LocalAudioFile>> = repository.observeFiles()
}

/** İndirilenler ekranı için geçici görünüm modeli (indirme motoru sonraki aşamada). */
class DownloadsViewModel(repository: DownloadsRepository) : ViewModel() {
    val downloads: StateFlow<List<DownloadedAudio>> = repository.observeDownloads()
}
