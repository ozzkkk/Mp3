package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbe
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbeException
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbeResult
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlError
import com.ozzkkk.mp3topluindirici.ui.feature.DirectAudioViewModel
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 5. aşama: doğrudan ses bağlantısı ekleme akışının davranış testleri.
 *
 * - Bağlantı doğrulaması ve sunucudan okunan gerçek dosya bilgisi
 * - Kuyruğa ekleme + WorkManager planlaması (4. aşama motoru yeniden yazılmadan)
 * - İlerlemenin Room'daki gerçek değerden gelmesi
 * - Tekrar ekleme engeli, hata ve yeniden deneme davranışı
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DirectAudioViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val validUrl = "https://ornek.com/muzik/parca.mp3"

    private val queueRepository = InMemoryQueueRepository()

    private val scheduler = RecordingScheduler()

    private val engine = QueueEngine(
        repository = queueRepository,
        scheduler = scheduler,
        permissionPolicy = AudioSourcePermissionPolicy(),
    )

    private class RecordingScheduler : QueueWorkScheduler {
        val items = mutableListOf<QueueItem>()
        override fun schedule(item: QueueItem): Boolean {
            items += item
            return true
        }

        override fun cancel(itemId: String) = Unit
    }

    private class FakeProbe(
        private val result: AudioLinkProbeResult,
        private val error: Throwable? = null,
    ) : AudioLinkProbe {
        var calls = 0
        override suspend fun probe(url: String): AudioLinkProbeResult {
            calls += 1
            error?.let { throw it }
            return result
        }
    }

    private fun probeResult(
        sizeBytes: Long? = 4_400_000L,
        fileName: String? = "parca.mp3",
    ) = AudioLinkProbeResult(
        finalUrl = validUrl,
        contentType = "audio/mpeg",
        fileName = fileName,
        sizeBytes = sizeBytes,
        acceptsRanges = true,
    )

    private fun viewModel(probe: AudioLinkProbe = FakeProbe(probeResult())) = DirectAudioViewModel(
        queueRepository = queueRepository,
        probe = probe,
        queueEngine = engine,
    )

    @Test
    fun `gecersiz baglanti hatasi gosterilir ve kuyruga eklenmez`() = runTest {
        val model = viewModel()
        model.onUrlChanged("https://www.youtube.com/watch?v=abc")
        model.onCheckLinkClicked()
        advanceUntilIdle()

        assertEquals(DirectAudioUrlError.YOUTUBE_NOT_ALLOWED, model.uiState.value.urlError)
        assertNull(model.uiState.value.checkedLink)
        assertTrue(queueRepository.observeItems().value.isEmpty())
        assertTrue(scheduler.items.isEmpty())
    }

    @Test
    fun `baglanti kontrol edilince gercek dosya adi bicim ve boyut gosterilir`() = runTest {
        val model = viewModel()
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()

        val state = model.uiState.value
        assertNull(state.urlError)
        assertEquals(validUrl, state.checkedLink?.url)
        assertEquals("parca.mp3", state.fileName)
        assertEquals(AudioFileFormat.MP3, state.format)
        assertEquals(4_400_000L, state.sizeBytes)
        assertTrue(state.canDownload)
    }

    @Test
    fun `indirme onaylaninca kuyruga eklenir ve workmanager planlanir`() = runTest {
        val model = viewModel()
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()
        model.onDownloadClicked()
        advanceUntilIdle()

        val queue = queueRepository.observeItems().value
        assertEquals(1, queue.size)
        assertEquals(QueueItemKind.DIRECT_AUDIO, queue.single().kind)
        assertEquals(validUrl, queue.single().sourceUrl)
        // Kuyruk motoru işlemi planlar ve durumu WAITING yapar (4. aşama motoru aynen kullanılır).
        assertEquals(QueueItemStatus.WAITING, queue.single().status)
        assertEquals(1, scheduler.items.size)
        assertNotNull(model.uiState.value.message)
        assertEquals(queue.single().id, model.uiState.value.item?.id)
    }

    @Test
    fun `ilerleme roomdaki gercek degerden gelir`() = runTest {
        val model = viewModel()
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()
        model.onDownloadClicked()
        advanceUntilIdle()

        val itemId = queueRepository.observeItems().value.single().id
        queueRepository.updateProgress(itemId, 42)
        advanceUntilIdle()

        assertEquals(42, model.uiState.value.item?.progress)
    }

    @Test
    fun `ayni baglanti ikinci kez kuyruga eklenmez`() = runTest {
        val model = viewModel()
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()
        model.onDownloadClicked()
        advanceUntilIdle()
        model.onDownloadClicked()
        advanceUntilIdle()

        assertEquals(1, queueRepository.observeItems().value.size)
        assertTrue(model.uiState.value.message?.contains("zaten kuyrukta") == true)
    }

    @Test
    fun `baglanti bilgisi alinamazsa uyari gosterilir ve indirme yine denenebilir`() = runTest {
        val model = viewModel(
            probe = FakeProbe(
                result = probeResult(),
                error = AudioLinkProbeException("Sunucu yanıtı: 503", retryable = true),
            ),
        )
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()

        val state = model.uiState.value
        assertNotNull(state.probeError)
        assertNull(state.probe)
        // Bağlantı doğrulaması geçtiği için indirme yine başlatılabilir (boyut uydurulmaz).
        assertTrue(state.canDownload)
    }

    @Test
    fun `tamamlanan indirme ve hata durumu kuyruk durumundan yansir`() = runTest {
        val model = viewModel()
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()
        model.onDownloadClicked()
        advanceUntilIdle()

        val itemId = queueRepository.observeItems().value.single().id
        queueRepository.setStatus(itemId, QueueItemStatus.COMPLETED, progress = 100)
        advanceUntilIdle()
        assertEquals(QueueItemStatus.COMPLETED, model.uiState.value.item?.status)
        assertEquals(100, model.uiState.value.item?.progress)

        // Hata durumu ve açıklaması da Room'dan okunur.
        queueRepository.setStatus(itemId, QueueItemStatus.FAILED, errorMessage = "Dosya sunucuda bulunamadı (404).")
        advanceUntilIdle()
        assertEquals(QueueItemStatus.FAILED, model.uiState.value.item?.status)
        assertEquals("Dosya sunucuda bulunamadı (404).", model.uiState.value.item?.errorMessage)
    }

    @Test
    fun `basarisiz islem yeniden denenir`() = runTest {
        val model = viewModel()
        model.onUrlChanged(validUrl)
        model.onCheckLinkClicked()
        advanceUntilIdle()
        model.onDownloadClicked()
        advanceUntilIdle()

        val itemId = queueRepository.observeItems().value.single().id
        queueRepository.setStatus(itemId, QueueItemStatus.FAILED, errorMessage = "Ağ kesintisi.")
        advanceUntilIdle()

        model.onRetryClicked()
        advanceUntilIdle()

        assertEquals(QueueItemStatus.WAITING, queueRepository.observeItems().value.single().status)
        assertEquals(2, scheduler.items.size)
        assertEquals(1, queueRepository.observeItems().value.single().retryCount)
    }
}
