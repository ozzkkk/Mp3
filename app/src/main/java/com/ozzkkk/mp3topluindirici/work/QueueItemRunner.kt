package com.ozzkkk.mp3topluindirici.work

import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import kotlinx.coroutines.CancellationException

/** Tek bir kuyruk işleminin çalıştırma sonucu. */
sealed interface QueueRunOutcome {
    data class Completed(val itemId: String) : QueueRunOutcome
    data class Failed(val itemId: String, val message: String) : QueueRunOutcome
    data class Skipped(val itemId: String, val reason: String) : QueueRunOutcome
    data class NotFound(val itemId: String) : QueueRunOutcome
}

/**
 * Tek bir kuyruk işlemini yürütür: veritabanından okur, işlemi sahiplenir (atomik `claimForRun`),
 * ilerlemeyi kaydeder ve sonucu yazar.
 *
 * Aynı işlemin iki kez çalıştırılmasını `claimForRun` engeller: yalnızca `PLANNED`, `WAITING`
 * veya `PAUSED` durumundaki satır `RUNNING` durumuna geçebilir. İkinci çalıştırma
 * [QueueRunOutcome.Skipped] döner ve yürütücü hiç çağrılmaz.
 */
class QueueItemRunner(
    private val repository: QueueRepository,
    private val executor: QueueTaskExecutor,
    private val progressStep: Int = 5,
) {

    suspend fun run(
        itemId: String,
        onWorkProgress: suspend (Int) -> Unit = {},
    ): QueueRunOutcome {
        val item = repository.getById(itemId) ?: return QueueRunOutcome.NotFound(itemId)

        if (item.status == QueueItemStatus.COMPLETED) {
            return QueueRunOutcome.Skipped(itemId, "İşlem zaten tamamlanmış.")
        }
        if (item.status == QueueItemStatus.RUNNING) {
            return QueueRunOutcome.Skipped(itemId, "İşlem zaten çalışıyor.")
        }
        if (!repository.claimForRun(itemId)) {
            return QueueRunOutcome.Skipped(itemId, "İşlem başka bir çalıştırma tarafından alındı.")
        }

        val runningItem = item.copy(
            status = QueueItemStatus.RUNNING,
            progress = 0,
            errorMessage = null,
        )
        var lastPersisted = -progressStep

        return try {
            executor.execute(runningItem) { progress ->
                val clamped = progress.coerceIn(0, 100)
                onWorkProgress(clamped)
                // Her yüzde için veritabanına yazmamak adına adım kısıtı uygulanır.
                if (clamped == 100 || clamped - lastPersisted >= progressStep) {
                    lastPersisted = clamped
                    repository.updateProgress(itemId, clamped)
                }
            }
            repository.setStatus(itemId, QueueItemStatus.COMPLETED, progress = 100, errorMessage = null)
            QueueRunOutcome.Completed(itemId)
        } catch (error: QueueTaskException) {
            repository.setStatus(
                id = itemId,
                status = QueueItemStatus.FAILED,
                progress = item.progress,
                errorMessage = error.userMessage,
            )
            QueueRunOutcome.Failed(itemId, error.userMessage)
        } catch (cancellation: CancellationException) {
            // Duraklatma/silme: işlem yarıda kaldı, "Devam et" ile sürdürülebilir.
            repository.setStatus(
                id = itemId,
                status = QueueItemStatus.PAUSED,
                progress = 0,
                errorMessage = "İşlem duraklatıldı.",
            )
            throw cancellation
        } catch (error: Exception) {
            val message = "Beklenmeyen hata: ${error.message ?: error::class.simpleName}"
            repository.setStatus(
                id = itemId,
                status = QueueItemStatus.FAILED,
                progress = 0,
                errorMessage = message,
            )
            QueueRunOutcome.Failed(itemId, message)
        }
    }
}
