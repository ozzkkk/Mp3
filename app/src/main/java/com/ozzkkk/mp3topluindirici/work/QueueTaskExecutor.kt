package com.ozzkkk.mp3topluindirici.work

import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy

/** Arka plan kuyruk işleminin yürütme sözleşmesi. */
interface QueueTaskExecutor {
    suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit)
}

/**
 * 2. aşama yürütücüsü: gerçek ses indirme yapmaz, yalnızca WorkManager + Room
 * altyapısının hazır olduğunu doğrular. İleride yalnızca indirme izni bulunan
 * kaynaklar için gerçek yürütücü bu sözleşmeyi uygulayacaktır.
 */
class PlaceholderQueueTaskExecutor(
    private val permissionPolicy: AudioSourcePermissionPolicy,
) : QueueTaskExecutor {

    override suspend fun execute(item: QueueItem, onProgress: suspend (Int) -> Unit) {
        val kind = permissionPolicy.kindOf(item.kind, item.sourceUrl)
        val permission = permissionPolicy.permissionFor(kind, item.sourceUrl)
        if (!permissionPolicy.canDownload(kind, permission)) {
            throw UnsupportedOperationException(
                "Bu kaynak için indirme izni doğrulanmadı. Gerçek ses indirme sonraki aşamada " +
                    "yalnızca izinli kaynaklar için etkinleştirilecek.",
            )
        }
        // İzinli kaynaklar için ileride gerçek indirme/dönüştürme adımları burada çalışır.
    }
}
