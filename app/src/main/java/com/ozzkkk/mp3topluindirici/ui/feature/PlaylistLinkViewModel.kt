package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.local.LastPlaylistStore
import com.ozzkkk.mp3topluindirici.data.local.StoredPlaylist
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
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidateDirectAudioUrlUseCase
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.work.QueueEngine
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
    /** Cihazda saklanan kopyadan geri yüklendi mi (API kotası harcanmadı). */
    val restoredFromStore: Boolean = false,
    /** Doğrudan ses bağlantısı girişi (mp3/m4a/wav/ogg). */
    val directAudioUrl: String = "",
    val directAudioError: DirectAudioUrlError? = null,
    /** Şu anda ekranda duran listenin bağlantısı; aynı liste için tekrar istek atılmasını önler. */
    val loadedUrl: String? = null,
)

class PlaylistLinkViewModel(
    private val playlistRepository: PlaylistRepository,
    private val queueRepository: QueueRepository,
    private val validatePlaylistUrl: ValidatePlaylistUrlUseCase,
    private val youtubePlaylistRepository: YouTubePlaylistRepository? = null,
    private val queueEngine: QueueEngine? = null,
    private val lastPlaylistStore: LastPlaylistStore? = null,
    private val validateDirectAudioUrl: ValidateDirectAudioUrlUseCase = ValidateDirectAudioUrlUseCase(),
) : ViewModel() {

    private val formState = MutableStateFlow(PlaylistLinkUiState())

    val uiState = combine(
        formState,
        playlistRepository.observeDrafts(),
    ) { form, drafts -> form.copy(drafts = drafts) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaylistLinkUiState())

    init {
        // Ekran her açıldığında son liste cihazdan geri yüklenir; ağ isteği yapılmaz.
        restoreLastPlaylist()
    }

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
        val currentState = formState.value
        // Zaten sürmekte olan bir istek varsa ikinci istek başlatılmaz (tekrar eden API çağrısını önler).
        if (currentState.isLoading) return
        val currentUrl = currentState.url
        when (val result = validatePlaylistUrl(currentUrl)) {
            is PlaylistUrlValidation.Invalid -> {
                formState.update { it.copy(error = result.error, infoMessage = null) }
            }
            is PlaylistUrlValidation.Valid -> {
                // Aynı liste ekranda zaten duruyorsa gereksiz API isteği yapılmaz (kota korunur).
                if (currentState.loadedUrl == result.link.url && currentState.playlist != null) {
                    formState.update {
                        it.copy(
                            infoMessage = "Bu liste zaten yüklü. Güncellemek için listeyi temizleyip yeniden getirin.",
                            fetchError = null,
                        )
                    }
                    return
                }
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
                                    restoredFromStore = false,
                                    loadedUrl = result.link.url,
                                )
                            }
                            // Yeni liste, cihazdaki eski listeyi ve seçimlerini değiştirir.
                            persistPlaylist(result.link.url, fetch.playlist, emptySet())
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
        persistSelection()
    }

    fun onSelectAll() {
        formState.update { state ->
            state.copy(selectedVideoIds = state.playlist?.tracks?.map { it.videoId }?.toSet().orEmpty())
        }
        persistSelection()
    }

    fun onClearSelection() {
        formState.update { it.copy(selectedVideoIds = emptySet()) }
        persistSelection()
    }

    /** Son kullanılan listeyi cihazdan siler; işlem kuyruğu (Room) korunur. */
    fun onClearLastPlaylist() {
        viewModelScope.launch {
            runCatching { lastPlaylistStore?.clear() }
        }
        formState.update {
            it.copy(
                playlist = null,
                selectedVideoIds = emptySet(),
                loadedUrl = null,
                restoredFromStore = false,
                fetchError = null,
                fetchErrorDetail = null,
                infoMessage = "Son liste cihazdan temizlendi. Kuyruktaki işler korunuyor.",
            )
        }
    }

    private fun restoreLastPlaylist() {
        val store = lastPlaylistStore ?: return
        viewModelScope.launch {
            val stored: StoredPlaylist = runCatching { store.read() }.getOrNull() ?: return@launch
            // Kullanıcı bu arada yeni bir liste getirdiyse üzerine yazma.
            if (formState.value.playlist != null) return@launch
            formState.update {
                it.copy(
                    url = it.url.ifBlank { stored.url },
                    playlist = stored.playlist,
                    selectedVideoIds = stored.selectedVideoIds,
                    restoredFromStore = true,
                    loadedUrl = stored.url,
                    isLoading = false,
                )
            }
        }
    }

    private fun persistPlaylist(url: String, playlist: PlaylistDetails, selected: Set<String>) {
        val store = lastPlaylistStore ?: return
        viewModelScope.launch {
            runCatching {
                store.save(
                    StoredPlaylist(
                        url = url,
                        playlist = playlist,
                        selectedVideoIds = selected,
                        savedAtMillis = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    private fun persistSelection() {
        val store = lastPlaylistStore ?: return
        val selected = formState.value.selectedVideoIds
        if (formState.value.loadedUrl == null) return
        viewModelScope.launch {
            runCatching { store.saveSelection(selected) }
        }
    }

    /** Seçilen parçaları Room kuyruğuna aktarır ve kuyruk motorunu çalıştırır. */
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
            // Kuyruk motoru hemen çalışır: izinli kaynaklar planlanır, izinsizler açıklamayla işaretlenir.
            val startResult = queueEngine?.startItems(queueItems.map { it.id })
            formState.update {
                it.copy(
                    selectedVideoIds = emptySet(),
                    enqueuedCount = it.enqueuedCount + queueItems.size,
                    infoMessage = "${queueItems.size} parça kuyruğa aktarıldı. " +
                        (startResult?.message ?: "Kuyruk ekranından Başlat ile çalıştırabilirsiniz."),
                )
            }
            persistSelection()
        }
    }

    fun onDirectAudioUrlChanged(value: String) {
        formState.update { it.copy(directAudioUrl = value, directAudioError = null, infoMessage = null) }
    }

    /**
     * İzinli doğrudan ses bağlantısını kuyruğa ekler ve gerçek indirmeyi başlatır.
     * YouTube adresleri burada reddedilir; liste okuma ayrı akıştadır.
     */
    fun onAddDirectAudioClicked() {
        val state = formState.value
        when (val result = validateDirectAudioUrl(state.directAudioUrl)) {
            is DirectAudioUrlValidation.Invalid -> {
                formState.update { it.copy(directAudioError = result.error, infoMessage = null) }
            }
            is DirectAudioUrlValidation.Valid -> {
                val now = System.currentTimeMillis()
                val item = QueueItem(
                    id = UUID.randomUUID().toString(),
                    title = result.link.suggestedFileName,
                    sourceUrl = result.link.url,
                    kind = QueueItemKind.DIRECT_AUDIO,
                    status = QueueItemStatus.PLANNED,
                    progress = 0,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                viewModelScope.launch {
                    queueRepository.enqueue(item)
                    val startResult = queueEngine?.startItems(listOf(item.id))
                    formState.update {
                        it.copy(
                            directAudioUrl = "",
                            directAudioError = null,
                            infoMessage = "Ses indirmesi kuyruğa eklendi. " +
                                (startResult?.message ?: "Kuyruk ekranından Başlat ile çalıştırabilirsiniz."),
                        )
                    }
                }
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
