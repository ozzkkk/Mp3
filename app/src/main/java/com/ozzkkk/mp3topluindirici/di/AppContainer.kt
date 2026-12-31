package com.ozzkkk.mp3topluindirici.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ozzkkk.mp3topluindirici.data.repository.AppPreferencesRepository
import com.ozzkkk.mp3topluindirici.data.repository.AudioSettingsRepository
import com.ozzkkk.mp3topluindirici.data.repository.DownloadsRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryAppPreferencesRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryAudioSettingsRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.data.repository.LocalAudioRepository
import com.ozzkkk.mp3topluindirici.data.repository.PlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.data.repository.StubDownloadsRepository
import com.ozzkkk.mp3topluindirici.data.repository.StubLocalAudioRepository
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase

/** Uygulama genelinde bağımlılıkların tek giriş noktası (elle bağımlılık enjeksiyonu). */
interface AppContainer {
    val playlistRepository: PlaylistRepository
    val queueRepository: QueueRepository
    val localAudioRepository: LocalAudioRepository
    val downloadsRepository: DownloadsRepository
    val audioSettingsRepository: AudioSettingsRepository
    val appPreferencesRepository: AppPreferencesRepository
    val validatePlaylistUrl: ValidatePlaylistUrlUseCase
}

class DefaultAppContainer : AppContainer {
    override val playlistRepository = InMemoryPlaylistRepository()
    override val queueRepository = InMemoryQueueRepository()
    override val localAudioRepository: LocalAudioRepository = StubLocalAudioRepository()
    override val downloadsRepository: DownloadsRepository = StubDownloadsRepository()
    override val audioSettingsRepository = InMemoryAudioSettingsRepository()
    override val appPreferencesRepository = InMemoryAppPreferencesRepository()
    override val validatePlaylistUrl = ValidatePlaylistUrlUseCase()
}

/** Composable ekranlar için kapsayıcıdan ViewModel oluşturan yardımcı. */
@Composable
inline fun <reified VM : ViewModel> rememberAppViewModel(
    container: AppContainer,
    crossinline create: (AppContainer) -> VM,
): VM {
    val factory = remember(container) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = create(container) as T
        }
    }
    return viewModel(factory = factory)
}
