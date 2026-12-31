package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.ui.feature.PlaylistLinkViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistLinkViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val playlistRepository = InMemoryPlaylistRepository()
    private val queueRepository = InMemoryQueueRepository()

    private fun viewModel() = PlaylistLinkViewModel(
        playlistRepository = playlistRepository,
        queueRepository = queueRepository,
        validatePlaylistUrl = ValidatePlaylistUrlUseCase(),
    )

    @Test
    fun `geçerli bağlantı taslaklara ve kuyruğa eklenir`() = runTest {
        val vm = viewModel()
        val url = "https://www.youtube.com/playlist?list=PL_abc"

        vm.onUrlChanged(url)
        vm.onAddLinkClicked()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(1, state.drafts.size)
        assertEquals(url, state.drafts.first().url)
        assertEquals("", state.url)
        assertNull(state.error)
        assertNotNull(state.infoMessage)

        val queueItems = queueRepository.observeItems().first()
        assertEquals(1, queueItems.size)
        assertEquals(url, queueItems.first().sourceUrl)
        assertEquals(QueueItemKind.PLAYLIST, queueItems.first().kind)
        assertEquals(QueueItemStatus.PLANNED, queueItems.first().status)

        vm.onInfoMessageShown()
        advanceUntilIdle()
        assertNull(vm.uiState.first().infoMessage)
    }

    @Test
    fun `geçersiz bağlantı hata gösterir ve kuyruğu değiştirmez`() = runTest {
        val vm = viewModel()

        vm.onUrlChanged("https://example.com/playlist?list=PL1")
        vm.onAddLinkClicked()
        advanceUntilIdle()

        assertEquals(PlaylistUrlError.UNSUPPORTED_HOST, vm.uiState.first().error)
        assertTrue(queueRepository.observeItems().first().isEmpty())
        assertTrue(playlistRepository.observeDrafts().first().isEmpty())
    }

    @Test
    fun `aynı bağlantı iki kez eklenmez`() = runTest {
        val vm = viewModel()
        val url = "https://www.youtube.com/playlist?list=PL_unique"

        vm.onUrlChanged(url)
        vm.onAddLinkClicked()
        advanceUntilIdle()
        vm.onUrlChanged(url)
        vm.onAddLinkClicked()
        advanceUntilIdle()

        assertEquals(1, playlistRepository.observeDrafts().first().size)
        assertEquals(1, queueRepository.observeItems().first().size)
    }
}
