package com.ozzkkk.mp3topluindirici.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ozzkkk.mp3topluindirici.di.AppContainer
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus

/**
 * Kuyruk işlemlerini arka planda yürüten WorkManager çalışanı.
 *
 * Durum ve ilerleme Room veritabanına yazılır; gerçek indirme yalnızca
 * [QueueTaskExecutor] izinli kaynak onayladığında gerçekleşir.
 */
class QueueWorker(
    appContext: Context,
    params: WorkerParameters,
    private val container: AppContainer,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getString(KEY_ITEM_ID) ?: return Result.failure()
        val repository = container.queueRepository
        val item = repository.observeItems().value.firstOrNull { it.id == itemId }
            ?: return Result.failure()

        return try {
            repository.setStatus(itemId, QueueItemStatus.RUNNING, progress = 0)
            container.queueTaskExecutor.execute(item) { progress ->
                repository.updateProgress(itemId, progress)
                setProgress(workDataOf(KEY_PROGRESS to progress))
            }
            repository.setStatus(itemId, QueueItemStatus.COMPLETED, progress = 100)
            Result.success(workDataOf(KEY_ITEM_ID to itemId, KEY_PROGRESS to 100))
        } catch (error: Exception) {
            repository.setStatus(
                id = itemId,
                status = QueueItemStatus.FAILED,
                progress = 0,
                errorMessage = error.message ?: "İşlem başarısız oldu.",
            )
            Result.failure(workDataOf(KEY_ITEM_ID to itemId))
        }
    }

    companion object {
        const val KEY_ITEM_ID = "queue_item_id"
        const val KEY_PROGRESS = "progress"
    }
}
