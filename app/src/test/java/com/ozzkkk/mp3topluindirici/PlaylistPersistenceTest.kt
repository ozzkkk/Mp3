package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.local.InMemoryLastPlaylistStore
import com.ozzkkk.mp3topluindirici.data.local.StoredPlaylist
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistResult
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubePlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistDetails
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistTrack
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.ui.feature.PlaylistLinkViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.PlaylistRowKeys
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Uzun listelerde (221 parça) kaydırma kararlılığı ve son listenin kalıcı saklanması.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistPersistenceTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playlistUrl = "https://www.youtube.com/playlist?list=PL_221"
    private val otherUrl = "https://www.youtube.com/playlist?list=PL_YENI"

    /** 221 parçalık liste; gerçek listelerde olduğu gibi tekrar eden video kimlikleri içerir. */
    private val bigTracks = (0 until 221).map { index ->
        val videoId = "vid${index % 200}"
        PlaylistTrack(
            videoId = videoId,
            title = "Parça $index",
            channelTitle = "Kanal ${index % 7}",
            durationMillis = (index + 1) * 1_000L,
            thumbnailUrl = "https://i.ytimg.com/$videoId.jpg",
        )
    }

    private val bigPlaylist = PlaylistDetails(
        id = "PL_221",
        title = "221 Parçalık Liste",
        channelTitle = "Büyük Kanal",
        thumbnailUrl = "https://i.ytimg.com/pl.jpg",
        tracks = bigTracks,
    )

    private val newPlaylist = PlaylistDetails(
        id = "PL_YENI",
        title = "Yeni Liste",
        channelTitle = "Yeni Kanal",
        thumbnailUrl = null,
        tracks = listOf(
            PlaylistTrack("yeni1", "Yeni Parça", "Yeni Kanal", 90_000L, "https://i.ytimg.com/yeni1.jpg"),
        ),
    )

    private class RecordingRepository(var result: PlaylistResult) : YouTubePlaylistRepository {
        var calls = 0
        override suspend fun fetchPlaylist(url: String): PlaylistResult {
            calls += 1
            return result
        }
    }

    private fun viewModel(
        repository: YouTubePlaylistRepository,
        store: InMemoryLastPlaylistStore,
    ) = PlaylistLinkViewModel(
        playlistRepository = InMemoryPlaylistRepository(),
        queueRepository = InMemoryQueueRepository(),
        validatePlaylistUrl = ValidatePlaylistUrlUseCase(),
        youtubePlaylistRepository = repository,
        lastPlaylistStore = store,
    )

    @Test
    fun `221 parcalik listede satir anahtarlari benzersizdir`() {
        val keys = bigTracks.mapIndexed { index, track -> PlaylistRowKeys.trackKey(index, track.videoId) }

        assertEquals(221, keys.size)
        assertEquals(221, keys.toSet().size)
        // Tekrar eden video kimliği olsa bile anahtarlar çakışmaz (LazyColumn çökme nedeni buydu).
        val duplicateKeys = bigTracks
            .mapIndexed { index, track -> PlaylistRowKeys.trackKey(index, track.videoId) }
            .groupBy { it }
            .filterValues { it.size > 1 }
        assertTrue(duplicateKeys.isEmpty())
    }

    @Test
    fun `ayni listede tekrar eden video kimligi anahtar cakismasi yaratmaz`() {
        val repeats = listOf("vid1", "vid1", "vid1")
        val keys = repeats.mapIndexed { index, id -> PlaylistRowKeys.trackKey(index, id) }

        assertEquals(repeats.size, keys.toSet().size)
        assertEquals("track:0:vid1", keys.first())
    }

    @Test
    fun `saklanan liste ekran acildiginda api cagrisi olmadan geri yuklenir`() = runTest {
        val store = InMemoryLastPlaylistStore(
            StoredPlaylist(
                url = playlistUrl,
                playlist = bigPlaylist,
                selectedVideoIds = setOf("vid1", "vid2"),
                savedAtMillis = 1_000L,
            ),
        )
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(221, state.playlist?.tracks?.size)
        assertEquals(playlistUrl, state.url)
        assertEquals(setOf("vid1", "vid2"), state.selectedVideoIds)
        assertTrue(state.restoredFromStore)
        assertEquals(0, repository.calls)
    }

    @Test
    fun `basarili okuma sonrasi liste cihaza kaydedilir`() = runTest {
        val store = InMemoryLastPlaylistStore()
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()

        val saved = requireNotNull(store.saved)
        assertEquals(playlistUrl, saved.url)
        assertEquals(221, saved.playlist.tracks.size)
        assertEquals(1, repository.calls)
    }

    @Test
    fun `ayni liste icin ikinci kez api istegi yapilmaz`() = runTest {
        val store = InMemoryLastPlaylistStore()
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()

        assertEquals(1, repository.calls)
        assertTrue(vm.uiState.first().infoMessage?.contains("zaten yüklü") == true)
    }

    @Test
    fun `yeni liste eski listeyi ve saklanan kaydi degistirir`() = runTest {
        val store = InMemoryLastPlaylistStore()
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()

        repository.result = PlaylistResult.Success(newPlaylist)
        vm.onUrlChanged(otherUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals("Yeni Liste", state.playlist?.title)
        assertEquals(1, state.playlist?.tracks?.size)
        assertEquals(otherUrl, store.saved?.url)
        assertEquals("Yeni Liste", store.saved?.playlist?.title)
    }

    @Test
    fun `secimler kalici saklanir ve geri yuklenir`() = runTest {
        val store = InMemoryLastPlaylistStore()
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()
        vm.onToggleTrack("vid3")
        vm.onToggleTrack("vid4")
        advanceUntilIdle()

        assertEquals(setOf("vid3", "vid4"), store.saved?.selectedVideoIds)

        val reopened = viewModel(repository, store)
        advanceUntilIdle()
        assertEquals(setOf("vid3", "vid4"), reopened.uiState.first().selectedVideoIds)
    }

    @Test
    fun `son listeyi temizleme kaydi siler ve ekrani bosaltir`() = runTest {
        val store = InMemoryLastPlaylistStore(
            StoredPlaylist(url = playlistUrl, playlist = bigPlaylist, savedAtMillis = 5L),
        )
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        advanceUntilIdle()
        vm.onClearLastPlaylist()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertNull(state.playlist)
        assertTrue(state.selectedVideoIds.isEmpty())
        assertNull(store.saved)

        val reopened = viewModel(repository, store)
        advanceUntilIdle()
        assertNull(reopened.uiState.first().playlist)
    }

    @Test
    fun `kayit yoksa ekran bos acilir ve api cagrisi yapilmaz`() = runTest {
        val store = InMemoryLastPlaylistStore()
        val repository = RecordingRepository(PlaylistResult.Success(bigPlaylist))

        val vm = viewModel(repository, store)
        advanceUntilIdle()

        assertNull(vm.uiState.first().playlist)
        assertEquals(0, repository.calls)
    }
}
