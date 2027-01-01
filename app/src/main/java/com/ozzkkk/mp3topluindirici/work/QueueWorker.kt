package com.ozzkkk.mp3topluindirici.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf

/**
 * Kuyruk işlemlerini arka planda yürüten WorkManager çalışanı.
 *
 * Gerçek yürütme [QueueItemRunner] içindedir: işlem sahiplenilir, ilerleme ve durum Room'a
 * yazılır, hata mesajı kullanıcıya gösterilmek üzere kaydedilir. Aynı işlem için ikinci bir
 * çalıştırma başlarsa yürütücü hiç çağrılmaz ([QueueRunOutcome.Skipped]).
 */
class QueueWorker(
    appContext: Context,
    params: WorkerParameters,
    private val runner: QueueItemRunner,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getString(KEY_ITEM_ID) ?: return Result.failure()

        return when (val outcome = runner.run(itemId) { progress ->
            setProgress(workDataOf(KEY_PROGRESS to progress))
        }) {
            is QueueRunOutcome.Completed -> Result.success(
                workDataOf(KEY_ITEM_ID to outcome.itemId, KEY_PROGRESS to 100),
            )
            is QueueRunOutcome.Failed -> Result.failure(
                workDataOf(KEY_ITEM_ID to outcome.itemId, KEY_ERROR to outcome.message),
            )
            is QueueRunOutcome.Skipped -> Result.success(
                workDataOf(KEY_ITEM_ID to outcome.itemId, KEY_SKIPPED to outcome.reason),
            )
            is QueueRunOutcome.RetryScheduled -> Result.retry()
            is QueueRunOutcome.NotFound -> Result.failure(
                workDataOf(KEY_ERROR to "Kuyruk işlemi bulunamadı."),
            )
        }
    }

    companion object {
        const val KEY_ITEM_ID = "queue_item_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error_message"
        const val KEY_SKIPPED = "skipped_reason"
    }
}
