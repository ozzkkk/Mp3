package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.repository.PlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistLink
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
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
)

class PlaylistLinkViewModel(
    private val playlistRepository: PlaylistRepository,
    private val queueRepository: QueueRepository,
    private val validatePlaylistUrl: ValidatePlaylistUrlUseCase,
) : ViewModel() {

    private val formState = MutableStateFlow(PlaylistLinkUiState())

    val uiState = combine(
        formState,
        playlistRepository.observeDrafts(),
    ) { form, drafts -> form.copy(drafts = drafts) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistLinkUiState())

    fun onUrlChanged(value: String) {
        formState.update { it.copy(url = value, error = null, infoMessage = null) }
    }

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

    fun onInfoMessageShown() {
        formState.update { it.copy(infoMessage = null) }
    }
}
