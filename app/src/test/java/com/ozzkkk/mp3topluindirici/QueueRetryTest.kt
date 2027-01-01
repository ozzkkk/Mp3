package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.work.QueueErrorReason
import com.ozzkkk.mp3topluindirici.work.QueueItemRunner
import com.ozzkkk.mp3topluindirici.work.QueueRunOutcome
import com.ozzkkk.mp3topluindirici.work.QueueTaskException
import com.ozzkkk.mp3topluindirici.work.QueueTaskExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Ağ kesintilerinde yeniden deneme, deneme sınırı ve işlemlerin sırayla yürütülmesi. */
class QueueRetryTest {

    private class FailingExecutor(private val retryable: Boolean) : QueueTaskExecutor {
        var calls = 0
        override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
            calls += 1
            throw QueueTaskException(
                reason = QueueErrorReason.READ_ERROR,
                userMessage = "Bağlantı kesildi",
                retryable = retryable,
            )
        }
    }

    private class ConcurrencyProbeExecutor : QueueTaskExecutor {
        private val active = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)

        override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
            val current = active.incrementAndGet()
            maxConcurrent.updateAndGet { previous -> maxOf(previous, current) }
            onProgress(50)
            delay(30)
            active.decrementAndGet()
            onProgress(100)
        }
    }

    private fun item(id: String) = QueueItem(
        id = id,
        title = "Parça $id",
        sourceUrl = "https://ornek.com/$id.mp3",
        kind = QueueItemKind.DIRECT_AUDIO,
        status = QueueItemStatus.PLANNED,
        createdAtMillis = System.currentTimeMillis(),
        updatedAtMillis = System.currentTimeMillis(),
    )

    @Test
    fun `gecici hata islemi yeniden denemeye alir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(item("1"))
        val executor = FailingExecutor(retryable = true)

        val outcome = QueueItemRunner(repository, executor).run("1")

        assertTrue(outcome is QueueRunOutcome.RetryScheduled)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.WAITING, stored.status)
        assertEquals(1, stored.retryCount)
        assertTrue(stored.errorMessage!!.contains("Yeniden denenecek"))
        assertEquals(1, executor.calls)
    }

    @Test
    fun `deneme siniri asilinca islem basarisiz olur`() = runTest {
        val repository = InMemoryQueueRepository()
        // retryCount = 3 → deneme sınırına ulaşılmış işlem artık yeniden denenmez.
        repository.enqueue(item("2").copy(retryCount = QueueItemRunner.DEFAULT_MAX_ATTEMPTS))
        val executor = FailingExecutor(retryable = true)

        val outcome = QueueItemRunner(repository, executor).run("2")

        assertTrue(outcome is QueueRunOutcome.Failed)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertEquals("Bağlantı kesildi", stored.errorMessage)
    }

    @Test
    fun `kalici hata yeniden denenmez`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(item("3"))
        val executor = FailingExecutor(retryable = false)

        val outcome = QueueItemRunner(repository, executor).run("3")

        assertTrue(outcome is QueueRunOutcome.Failed)
        assertEquals(QueueItemStatus.FAILED, repository.observeItems().first().first().status)
    }

    @Test
    fun `kuyruk islemleri ayni anda tek tek calisir`() = runBlocking {
        val repository = InMemoryQueueRepository()
        repository.enqueueAll((1..3).map { item("is-$it") })
        val executor = ConcurrencyProbeExecutor()
        val runner = QueueItemRunner(repository, executor, executionGate = Mutex())

        val jobs = (1..3).map { index ->
            launch(Dispatchers.Default) { runner.run("is-$index") }
        }
        jobs.forEach { it.join() }

        assertEquals(1, executor.maxConcurrent.get())
        val items = repository.observeItems().first()
        assertTrue(items.all { it.status == QueueItemStatus.COMPLETED })
    }
}
