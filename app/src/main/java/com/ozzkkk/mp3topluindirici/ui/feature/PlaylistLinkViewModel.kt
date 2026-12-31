package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistFetchError
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistResult
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubePlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.PlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistDetails
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistLink
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class PlaylistLinkUiState(
    val url: String = "",
    val error: PlaylistUrlError? = null,
    val drafts: List<PlaylistLink> = emptyList(),
    val infoMessage: String? = null,
    val playlist: PlaylistDetails? = null,
    val isLoading: Boolean = false,
    val fetchError: PlaylistFetchError? = null,
    val fetchErrorDetail: String? = null,
    val selectedVideoIds: Set<String> = emptySet(),
    val enqueuedCount: Int = 0,
)

class PlaylistLinkViewModel(
    private val playlistRepository: PlaylistRepository,
    private val queueRepository: QueueRepository,
    private val validatePlaylistUrl: ValidatePlaylistUrlUseCase,
    private val youtubePlaylistRepository: YouTubePlaylistRepository? = null,
    private val workScheduler: QueueWorkScheduler? = null,
) : ViewModel() {

    private val formState = MutableStateFlow(PlaylistLinkUiState())

    val uiState = combine(
        formState,
        playlistRepository.observeDrafts(),
    ) { form, drafts -> form.copy(drafts = drafts) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaylistLinkUiState())

    fun onUrlChanged(value: String) {
        formState.update {
            it.copy(url = value, error = null, infoMessage = null, fetchError = null)
        }
    }

    /** 1. aşama davranışı: bağlantıyı doğrulayıp taslak olarak kuyruğa ekler. */
    fun onAddLinkClicked() {
        when (val result = validatePlaylistUrl(formState.value.url)) {
            is PlaylistUrlValidation.Invalid -> {
                formState.update { it.copy(error = result.error, infoMessage = null) }
            }
            is PlaylistUrlValidation.Valid -> {
                viewModelScope.launch {
                    playlistRepository.addDraft(result.link)
                    queueRepository.enqueue(
                        QueueItem(
                            id = UUID.randomUUID().toString(),
                            title = "YouTube listesi",
                            sourceUrl = result.link.url,
                            kind = QueueItemKind.PLAYLIST,
                            status = QueueItemStatus.PLANNED,
                        ),
                    )
                    formState.update {
                        it.copy(
                            url = "",
                            error = null,
                            infoMessage = "Bağlantı kuyruğa taslak olarak eklendi. İndirme sonraki aşamada başlayacak.",
                        )
                    }
                }
            }
        }
    }

    /** 2. aşama: YouTube Data API ile oynatma listesi meta verilerini okur (ses indirmez). */
    fun onFetchPlaylistClicked() {
        val currentUrl = formState.value.url
        when (val result = validatePlaylistUrl(currentUrl)) {
            is PlaylistUrlValidation.Invalid -> {
                formState.update { it.copy(error = result.error, infoMessage = null) }
            }
            is PlaylistUrlValidation.Valid -> {
                val repository = youtubePlaylistRepository
                if (repository == null) {
                    formState.update { it.copy(fetchError = PlaylistFetchError.API_KEY_MISSING) }
                    return
                }
                viewModelScope.launch {
                    formState.update {
                        it.copy(
                            isLoading = true,
                            error = null,
                            fetchError = null,
                            fetchErrorDetail = null,
                            infoMessage = null,
                        )
                    }
                    when (val fetch = repository.fetchPlaylist(result.link.url)) {
                        is PlaylistResult.Success -> {
                            playlistRepository.addDraft(result.link)
                            formState.update {
                                it.copy(
                                    isLoading = false,
                                    playlist = fetch.playlist,
                                    selectedVideoIds = emptySet(),
                                    enqueuedCount = 0,
                                )
                            }
                        }
                        is PlaylistResult.Error -> {
                            formState.update {
                                it.copy(
                                    isLoading = false,
                                    fetchError = fetch.error,
                                    fetchErrorDetail = fetch.detail,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun onToggleTrack(videoId: String) {
        formState.update { state ->
            val selected = state.selectedVideoIds
            state.copy(
                selectedVideoIds = if (videoId in selected) selected - videoId else selected + videoId,
            )
        }
    }

    fun onSelectAll() {
        formState.update { state ->
            state.copy(selectedVideoIds = state.playlist?.tracks?.map { it.videoId }?.toSet().orEmpty())
        }
    }

    fun onClearSelection() {
        formState.update { it.copy(selectedVideoIds = emptySet()) }
    }

    /** Seçilen parçaları Room kuyruğuna aktarır ve izin kontrolünden geçenler için iş zamanlar. */
    fun onEnqueueSelected() {
        val state = formState.value
        val playlist = state.playlist ?: return
        val selected = playlist.tracks.filter { it.videoId in state.selectedVideoIds }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val queueItems = selected.map { track ->
                QueueItem(
                    id = UUID.randomUUID().toString(),
                    title = track.title,
                    sourceUrl = "https://www.youtube.com/watch?v=${track.videoId}",
                    kind = QueueItemKind.PLAYLIST,
                    status = QueueItemStatus.PLANNED,
                    channelTitle = track.channelTitle,
                    thumbnailUrl = track.thumbnailUrl,
                    durationMillis = track.durationMillis,
                    videoId = track.videoId,
                    progress = 0,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            }
            queueRepository.enqueueAll(queueItems)
            queueItems.forEach { workScheduler?.schedule(it) }
            formState.update {
                it.copy(
                    selectedVideoIds = emptySet(),
                    enqueuedCount = it.enqueuedCount + queueItems.size,
                    infoMessage = "${queueItems.size} parça kuyruğa aktarıldı. " +
                        "YouTube ses indirmesi bu aşamada başlatılmaz.",
                )
            }
        }
    }

    fun onInfoMessageShown() {
        formState.update { it.copy(infoMessage = null) }
    }

    fun onFetchErrorShown() {
        formState.update { it.copy(fetchError = null, fetchErrorDetail = null) }
    }
}
