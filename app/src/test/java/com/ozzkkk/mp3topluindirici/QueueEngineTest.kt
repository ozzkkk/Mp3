package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.work.LocalAudioQueueTaskExecutor
import com.ozzkkk.mp3topluindirici.work.QueueEngine
import com.ozzkkk.mp3topluindirici.work.QueueItemRunner
import com.ozzkkk.mp3topluindirici.work.QueueRunOutcome
import com.ozzkkk.mp3topluindirici.work.QueueTaskExecutor
import com.ozzkkk.mp3topluindirici.work.QueueWorkScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 3. aşama kuyruk motoru: planlama, gerçek yürütme, ilerleme, duraklatma/devam, hata mesajları
 * ve aynı işlemin iki kez çalıştırılmaması.
 */
class QueueEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val permissionPolicy = AudioSourcePermissionPolicy()

    private class RecordingScheduler(private val accept: Boolean = true) : QueueWorkScheduler {
        val scheduled = mutableListOf<String>()
        val cancelled = mutableListOf<String>()

        override fun schedule(item: QueueItem): Boolean {
            scheduled += item.id
            return accept
        }

        override fun cancel(itemId: String) {
            cancelled += itemId
        }
    }

    private class CountingExecutor(private val succeed: Boolean = true) : QueueTaskExecutor {
        var calls = 0
        override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
            calls += 1
            onProgress(50)
            if (!succeed) error("yürütücü hatası")
        }
    }

    private fun localItem(
        id: String = "yerel-1",
        path: String = "/tmp/parca.mp3",
        status: QueueItemStatus = QueueItemStatus.PLANNED,
    ) = QueueItem(
        id = id,
        title = "Yerel parça",
        sourceUrl = "file://$path",
        kind = QueueItemKind.LOCAL_CONVERSION,
        status = status,
        updatedAtMillis = System.currentTimeMillis(),
        createdAtMillis = System.currentTimeMillis(),
    )

    private fun youtubeItem(id: String = "yt-1", status: QueueItemStatus = QueueItemStatus.PLANNED) = QueueItem(
        id = id,
        title = "YouTube parça",
        sourceUrl = "https://www.youtube.com/watch?v=abcdefghijk",
        kind = QueueItemKind.PLAYLIST,
        status = status,
        updatedAtMillis = System.currentTimeMillis(),
        createdAtMillis = System.currentTimeMillis(),
    )

    private fun engine(repository: InMemoryQueueRepository, scheduler: QueueWorkScheduler) =
        QueueEngine(repository, scheduler, permissionPolicy)

    // ---------------------------------------------------------------- planlama

    @Test
    fun `yerel dosya islemi planlanir ve bekleme durumuna gecer`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem())
        val scheduler = RecordingScheduler()

        val result = engine(repository, scheduler).startPending()

        assertEquals(1, result.scheduled)
        assertEquals(0, result.blocked)
        assertEquals(listOf("yerel-1"), scheduler.scheduled)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.WAITING, stored.status)
    }

    @Test
    fun `youtube kaynagi planlanmaz ve aciklayici hata ile isaretlenir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(youtubeItem())
        val scheduler = RecordingScheduler()

        val result = engine(repository, scheduler).startPending()

        assertEquals(0, result.scheduled)
        assertEquals(1, result.blocked)
        assertTrue(scheduler.scheduled.isEmpty())
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertNotNull(stored.errorMessage)
        assertTrue(stored.errorMessage!!.contains("YouTube"))
        assertTrue(result.message.contains("indirme izni"))
    }

    @Test
    fun `ayni islem iki kez planlanmaz`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem())
        val scheduler = RecordingScheduler()
        val engine = engine(repository, scheduler)

        engine.startPending()
        val second = engine.startPending()

        assertEquals(1, scheduler.scheduled.size)
        assertEquals(0, second.scheduled)
        assertEquals(0, second.blocked)
    }

    @Test
    fun `planlanamayan islem hata mesaji ile isaretlenir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem())
        val scheduler = RecordingScheduler(accept = false)

        engine(repository, scheduler).startPending()

        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertTrue(stored.errorMessage!!.contains("WorkManager"))
    }

    // ---------------------------------------------------------------- duraklat / devam

    @Test
    fun `duraklatma calisan islemi durdurur ve ilerlemeyi korur`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(status = QueueItemStatus.RUNNING).copy(progress = 40))
        val scheduler = RecordingScheduler()

        val paused = engine(repository, scheduler).pauseRunning()

        assertEquals(1, paused)
        assertEquals(listOf("yerel-1"), scheduler.cancelled)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.PAUSED, stored.status)
        assertEquals(40, stored.progress)
        assertTrue(stored.errorMessage!!.contains("duraklat"))
    }

    @Test
    fun `devam et duraklatilmis islemi yeniden planlar`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(status = QueueItemStatus.PAUSED))
        val scheduler = RecordingScheduler()

        val result = engine(repository, scheduler).resumePaused()

        assertEquals(1, result.scheduled)
        assertEquals(listOf("yerel-1"), scheduler.scheduled)
        assertEquals(QueueItemStatus.WAITING, repository.observeItems().first().first().status)
    }

    @Test
    fun `uygulama kapaninca yarida kalan islemler duraklatilir`() = runTest {
        val repository = InMemoryQueueRepository()
        val now = System.currentTimeMillis()
        repository.enqueue(
            localItem(status = QueueItemStatus.RUNNING).copy(updatedAtMillis = now - 10 * 60 * 1000),
        )
        repository.enqueue(
            youtubeItem(id = "yt-2", status = QueueItemStatus.RUNNING)
                .copy(updatedAtMillis = now),
        )
        val scheduler = RecordingScheduler()

        val recovered = engine(repository, scheduler).recoverInterrupted(nowMillis = now)

        assertEquals(1, recovered)
        val items = repository.observeItems().first()
        assertEquals(QueueItemStatus.PAUSED, items.first { it.id == "yerel-1" }.status)
        // Az önce güncellenen (gerçekten çalışan) işlem korunur.
        assertEquals(QueueItemStatus.RUNNING, items.first { it.id == "yt-2" }.status)
    }

    // ---------------------------------------------------------------- gerçek yürütme

    @Test
    fun `yerel mp3 dosyasi gercekten okunur ve islem tamamlanir`() = runTest {
        val mp3 = createFakeMp3("gercek.mp3", sizeBytes = 200_000)
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(path = mp3.absolutePath))

        val progressValues = mutableListOf<Int>()
        val runner = QueueItemRunner(repository, LocalAudioQueueTaskExecutor(permissionPolicy))

        val outcome = runner.run("yerel-1") { progress -> progressValues += progress }

        assertTrue(outcome is QueueRunOutcome.Completed)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.COMPLETED, stored.status)
        assertEquals(100, stored.progress)
        // İlerleme gerçek okunan baytlardan gelir: birden fazla ara adım bildirilir.
        assertTrue(progressValues.size >= 2)
        assertEquals(100, progressValues.last())
    }

    @Test
    fun `kaynak dosya yoksa aciklayici hata kaydedilir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(path = "/olmayan/dosya.mp3"))
        val runner = QueueItemRunner(repository, LocalAudioQueueTaskExecutor(permissionPolicy))

        val outcome = runner.run("yerel-1")

        assertTrue(outcome is QueueRunOutcome.Failed)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertTrue(stored.errorMessage!!.contains("bulunamadı"))
    }

    @Test
    fun `mp3 olmayan dosya reddedilir`() = runTest {
        val file = tempFolder.newFile("metin.mp3")
        file.writeBytes("bu bir ses dosyası değil".toByteArray())
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(path = file.absolutePath))
        val runner = QueueItemRunner(repository, LocalAudioQueueTaskExecutor(permissionPolicy))

        runner.run("yerel-1")

        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertTrue(stored.errorMessage!!.contains("MP3"))
    }

    @Test
    fun `youtube islemi icin gercek yurutucu calismaz ve aciklayici hata verir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(youtubeItem())
        val runner = QueueItemRunner(repository, LocalAudioQueueTaskExecutor(permissionPolicy))

        val outcome = runner.run("yt-1")

        assertTrue(outcome is QueueRunOutcome.Failed)
        assertTrue((outcome as QueueRunOutcome.Failed).message.contains("YouTube"))
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertTrue(stored.errorMessage!!.contains("YouTube"))
    }

    @Test
    fun `calisan islem ikinci kez baslatilmaz`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(status = QueueItemStatus.RUNNING))
        val executor = CountingExecutor()

        val outcome = QueueItemRunner(repository, executor).run("yerel-1")

        assertTrue(outcome is QueueRunOutcome.Skipped)
        assertEquals(0, executor.calls)
    }

    @Test
    fun `tamamlanan islem yeniden calistirilmaz`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem(status = QueueItemStatus.COMPLETED).copy(progress = 100))
        val executor = CountingExecutor()

        val outcome = QueueItemRunner(repository, executor).run("yerel-1")

        assertTrue(outcome is QueueRunOutcome.Skipped)
        assertEquals(0, executor.calls)
    }

    @Test
    fun `birden fazla dosya sirayla islenir`() = runTest {
        val first = createFakeMp3("bir.mp3", 150_000)
        val second = createFakeMp3("iki.mp3", 120_000)
        val repository = InMemoryQueueRepository()
        repository.enqueueAll(
            listOf(
                localItem(id = "1", path = first.absolutePath),
                localItem(id = "2", path = second.absolutePath),
            ),
        )
        val scheduler = RecordingScheduler()
        val engine = engine(repository, scheduler)

        val result = engine.startPending()
        val runner = QueueItemRunner(repository, LocalAudioQueueTaskExecutor(permissionPolicy))
        result.let { scheduler.scheduled.forEach { id -> runner.run(id) } }

        assertEquals(2, result.scheduled)
        val items = repository.observeItems().first()
        assertTrue(items.all { it.status == QueueItemStatus.COMPLETED })
        assertTrue(items.all { it.progress == 100 })
    }

    @Test
    fun `beklenmeyen yurutucu hatasi kullaniciya bildirilir`() = runTest {
        val repository = InMemoryQueueRepository()
        repository.enqueue(localItem())
        val runner = QueueItemRunner(repository, CountingExecutor(succeed = false))

        val outcome = runner.run("yerel-1")

        assertTrue(outcome is QueueRunOutcome.Failed)
        val stored = repository.observeItems().first().first()
        assertEquals(QueueItemStatus.FAILED, stored.status)
        assertTrue(stored.errorMessage!!.contains("hata"))
    }

    private fun createFakeMp3(name: String, sizeBytes: Int): File {
        val file = tempFolder.newFile(name)
        // ID3 etiketi ile başlayan gerçek bayt içeriği (ağdan indirme yok, yerel dosya).
        val bytes = ByteArray(sizeBytes)
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        for (index in 3 until sizeBytes) bytes[index] = (index % 251).toByte()
        file.writeBytes(bytes)
        return file
    }
}
