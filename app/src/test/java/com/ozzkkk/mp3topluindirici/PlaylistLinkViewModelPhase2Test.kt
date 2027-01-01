package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistFetchError
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistResult
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubePlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistDetails
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistTrack
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.ui.feature.PlaylistLinkViewModel
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistLinkViewModelPhase2Test {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playlistUrl = "https://www.youtube.com/playlist?list=PL_TEST"
    private val tracks = listOf(
        PlaylistTrack("vid1", "Birinci Parça", "Sanatçı A", 125_000L, "https://img/1.jpg"),
        PlaylistTrack("vid2", "İkinci Parça", "Sanatçı B", 240_000L, "https://img/2.jpg"),
    )
    private val playlist = PlaylistDetails(
        id = "PL_TEST",
        title = "Test Listesi",
        channelTitle = "Kanal",
        thumbnailUrl = "https://img/pl.jpg",
        tracks = tracks,
    )

    private val queueRepository = InMemoryQueueRepository()
    private val fakeScheduler = object : QueueWorkScheduler {
        val scheduled = mutableListOf<QueueItem>()
        override fun schedule(item: QueueItem): Boolean {
            scheduled += item
            return false
        }
        override fun cancel(itemId: String) = Unit
    }

    private fun viewModel(result: PlaylistResult) = PlaylistLinkViewModel(
        playlistRepository = InMemoryPlaylistRepository(),
        queueRepository = queueRepository,
        validatePlaylistUrl = ValidatePlaylistUrlUseCase(),
        youtubePlaylistRepository = object : YouTubePlaylistRepository {
            override suspend fun fetchPlaylist(url: String): PlaylistResult = result
        },
        queueEngine = QueueEngine(queueRepository, fakeScheduler, AudioSourcePermissionPolicy()),
    )

    @Test
    fun `liste okunur secim yapilir ve secilen parcalar kuyruga aktarilir`() = runTest {
        val vm = viewModel(PlaylistResult.Success(playlist))
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()

        assertEquals("Test Listesi", vm.uiState.first().playlist?.title)
        assertEquals(2, vm.uiState.first().playlist?.tracks?.size)
        assertEquals(emptySet<String>(), vm.uiState.first().selectedVideoIds)

        vm.onToggleTrack("vid1")
        advanceUntilIdle()
        assertEquals(setOf("vid1"), vm.uiState.first().selectedVideoIds)

        vm.onSelectAll()
        advanceUntilIdle()
        assertEquals(setOf("vid1", "vid2"), vm.uiState.first().selectedVideoIds)

        vm.onClearSelection()
        advanceUntilIdle()
        assertEquals(emptySet<String>(), vm.uiState.first().selectedVideoIds)

        vm.onSelectAll()
        vm.onToggleTrack("vid2")
        advanceUntilIdle()
        vm.onEnqueueSelected()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.first().enqueuedCount)
        assertEquals(emptySet<String>(), vm.uiState.first().selectedVideoIds)

        val queued = queueRepository.observeItems().first()
        assertEquals(1, queued.size)
        assertEquals("vid1", queued.first().videoId)
        assertEquals("Birinci Parça", queued.first().title)
        assertEquals("Sanatçı A", queued.first().channelTitle)
        assertEquals(125_000L, queued.first().durationMillis)
        assertEquals("https://img/1.jpg", queued.first().thumbnailUrl)
        // 3. aşama: YouTube ses indirmesi desteklenmediği için işlem planlanmaz, açıklamayla işaretlenir.
        assertEquals(QueueItemStatus.FAILED, queued.first().status)
        assertTrue(queued.first().errorMessage!!.contains("YouTube"))
        assertTrue(fakeScheduler.scheduled.isEmpty())
    }

    @Test
    fun `api anahtari eksikse hata gosterilir ve kuyruk degismez`() = runTest {
        val vm = viewModel(PlaylistResult.Error(PlaylistFetchError.API_KEY_MISSING))
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()

        assertEquals(PlaylistFetchError.API_KEY_MISSING, vm.uiState.first().fetchError)
        assertEquals(null, vm.uiState.first().playlist)
        assertTrue(queueRepository.observeItems().first().isEmpty())
        assertTrue(fakeScheduler.scheduled.isEmpty())
    }

    @Test
    fun `tum parcalar secilip kuyruga aktarilabilir`() = runTest {
        val vm = viewModel(PlaylistResult.Success(playlist))
        vm.onUrlChanged(playlistUrl)
        vm.onFetchPlaylistClicked()
        advanceUntilIdle()
        vm.onSelectAll()
        vm.onEnqueueSelected()
        advanceUntilIdle()

        val items = queueRepository.observeItems().first()
        assertEquals(2, items.size)
        assertEquals("vid1", items[0].videoId)
        assertEquals("Sanatçı B", items[1].channelTitle)
        assertEquals(240_000L, items[1].durationMillis)
        assertEquals("https://img/2.jpg", items[1].thumbnailUrl)
        assertTrue(items.all { it.status == QueueItemStatus.FAILED })
        assertTrue(items.all { !it.errorMessage.isNullOrBlank() })
    }
}
