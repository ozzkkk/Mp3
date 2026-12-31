package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.model.QueueStatusFilter
import com.ozzkkk.mp3topluindirici.ui.feature.QueueViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.filterLabel
import com.ozzkkk.mp3topluindirici.ui.feature.formatDuration
import com.ozzkkk.mp3topluindirici.ui.feature.statusLabel
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QueueViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun item(id: String, status: QueueItemStatus) = QueueItem(
        id = id,
        title = "Parça $id",
        sourceUrl = "file:///tmp/parca-$id.mp3",
        kind = QueueItemKind.LOCAL_CONVERSION,
        status = status,
        updatedAtMillis = System.currentTimeMillis(),
        progress = when (status) {
            QueueItemStatus.RUNNING -> 40
            QueueItemStatus.COMPLETED -> 100
            else -> 0
        },
        errorMessage = if (status == QueueItemStatus.FAILED) "hata" else null,
    )

    @Test
    fun `durum filtreleri dogru sonuc verir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueueAll(
            listOf(
                item("1", QueueItemStatus.PLANNED),
                item("2", QueueItemStatus.RUNNING),
                item("3", QueueItemStatus.COMPLETED),
                item("4", QueueItemStatus.FAILED),
            ),
        )
        val vm = QueueViewModel(repository)
        advanceUntilIdle()

        assertEquals(4, vm.visibleItems.first().size)
        assertEquals(1, vm.failedCount.first())

        vm.setFilter(QueueStatusFilter.PENDING)
        advanceUntilIdle()
        assertEquals(listOf("1"), vm.visibleItems.first().map { it.id })

        vm.setFilter(QueueStatusFilter.RUNNING)
        advanceUntilIdle()
        assertEquals(listOf("2"), vm.visibleItems.first().map { it.id })

        vm.setFilter(QueueStatusFilter.COMPLETED)
        advanceUntilIdle()
        assertEquals(listOf("3"), vm.visibleItems.first().map { it.id })

        vm.setFilter(QueueStatusFilter.FAILED)
        advanceUntilIdle()
        assertEquals(listOf("4"), vm.visibleItems.first().map { it.id })
    }

    @Test
    fun `basarisiz islemler yeniden denenebilir ve silinebilir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueueAll(
            listOf(item("1", QueueItemStatus.FAILED), item("2", QueueItemStatus.COMPLETED)),
        )
        val scheduler = object : QueueWorkScheduler {
            val attempted = mutableListOf<String>()
            override fun schedule(item: QueueItem): Boolean {
                attempted += item.id
                return false
            }
            override fun cancel(itemId: String) = Unit
        }
        val engine = QueueEngine(repository, scheduler, AudioSourcePermissionPolicy())
        val vm = QueueViewModel(repository, engine)

        vm.retry("1")
        advanceUntilIdle()

        val retried = repository.observeItems().first().first { it.id == "1" }
        assertEquals(QueueItemStatus.WAITING, retried.status)
        assertEquals(1, retried.retryCount)
        assertEquals(listOf("1"), scheduler.attempted)

        vm.delete("2")
        advanceUntilIdle()
        assertEquals(listOf("1"), repository.observeItems().first().map { it.id })
    }

    @Test
    fun `biçimlendirme yardımcıları`() {
        assertEquals("03:45", formatDuration(225_000L))
        assertEquals("1:02:03", formatDuration(3_723_000L))
        assertEquals("--:--", formatDuration(0L))
        assertEquals("Bekleyen", statusLabel(QueueItemStatus.PLANNED))
        assertEquals("İşlenen", statusLabel(QueueItemStatus.RUNNING))
        assertEquals("Tamamlandı", statusLabel(QueueItemStatus.COMPLETED))
        assertEquals("Başarısız", statusLabel(QueueItemStatus.FAILED))
        assertEquals("Tümü", filterLabel(QueueStatusFilter.ALL))
    }
}
