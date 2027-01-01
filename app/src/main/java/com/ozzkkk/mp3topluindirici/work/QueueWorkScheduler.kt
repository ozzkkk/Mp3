package com.ozzkkk.mp3topluindirici.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourceKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import java.util.concurrent.TimeUnit

/** Arka plan işlerini zamanlama sözleşmesi. */
interface QueueWorkScheduler {
    fun schedule(item: QueueItem): Boolean
    fun cancel(itemId: String)
}

/** İzin politikasını kontrol ederek yalnızca uygun kaynaklar için WorkManager işi oluşturur. */
class WorkManagerQueueScheduler(
    private val context: Context,
    private val permissionPolicy: AudioSourcePermissionPolicy,
) : QueueWorkScheduler {

    override fun schedule(item: QueueItem): Boolean {
        // İndirme izni doğrulanmayan kaynaklar (YouTube ses indirmesi) hiç planlanmaz.
        if (!permissionPolicy.canSchedule(item)) return false

        val isLocalSource = permissionPolicy.kindOf(item.kind, item.sourceUrl) == AudioSourceKind.LOCAL_FILE
        val constraints = Constraints.Builder().apply {
            // Yerel dosya işlemi ağ gerektirmez; uzak kaynaklar için bağlantı şartı korunur.
            if (!isLocalSource) setRequiredNetworkType(NetworkType.CONNECTED)
        }.build()

        val request = OneTimeWorkRequestBuilder<QueueWorker>()
            .setInputData(workDataOf(QueueWorker.KEY_ITEM_ID to item.id))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(item.id), ExistingWorkPolicy.KEEP, request)
        return true
    }

    override fun cancel(itemId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(itemId))
    }

    private fun workName(itemId: String): String = "queue_item_$itemId"
}
