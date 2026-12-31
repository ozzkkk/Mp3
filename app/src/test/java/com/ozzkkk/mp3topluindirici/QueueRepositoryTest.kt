package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueRepositoryTest {

    private fun item(id: String, status: QueueItemStatus = QueueItemStatus.PLANNED) = QueueItem(
        id = id,
        title = "Parça $id",
        sourceUrl = "https://www.youtube.com/watch?v=$id",
        videoId = id,
        status = status,
    )

    @Test
    fun `toplu ekleme ve yinelenen kayit engeli`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueueAll(listOf(item("a"), item("b"), item("a")))

        val items = repository.observeItems().first()
        assertEquals(2, items.size)
        assertTrue(items.all { it.isPending })
    }

    @Test
    fun `ilerleme ve durum guncellenir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(item("a"))

        repository.setStatus("a", QueueItemStatus.RUNNING, 25)
        assertEquals(QueueItemStatus.RUNNING, repository.observeItems().first().first().status)
        assertEquals(25, repository.observeItems().first().first().progress)

        repository.setStatus("a", QueueItemStatus.FAILED, 0, "ağ hatası")
        assertEquals(QueueItemStatus.FAILED, repository.observeItems().first().first().status)
        assertEquals("ağ hatası", repository.observeItems().first().first().errorMessage)

        repository.updateProgress("a", 150)
        assertEquals(100, repository.observeItems().first().first().progress)
    }

    @Test
    fun `basarisiz islem yeniden denenir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(item("a", QueueItemStatus.FAILED))

        repository.retry("a")

        val retried = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.PLANNED, retried.status)
        assertEquals(0, retried.progress)
        assertNull(retried.errorMessage)
        assertEquals(1, retried.retryCount)
    }

    @Test
    fun `islem kuyruktan kaldirilir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueueAll(listOf(item("a"), item("b")))

        repository.delete("a")

        assertEquals(listOf("b"), repository.observeItems().first().map { it.id })
    }
}
