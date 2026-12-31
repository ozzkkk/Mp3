package com.ozzkkk.mp3topluindirici.work

import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy

/** Kuyruk başlatma denemesinin sonucu (kullanıcıya gösterilecek sayaçlar). */
data class QueueStartResult(
    val scheduled: Int = 0,
    val blocked: Int = 0,
    val skipped: Int = 0,
) {
    val total: Int get() = scheduled + blocked + skipped

    val message: String
        get() = when {
            total == 0 -> "Başlatılacak işlem yok."
            blocked == 0 && skipped == 0 -> "$scheduled işlem başlatıldı."
            blocked == 0 -> "$scheduled işlem başlatıldı, $skipped işlem atlandı."
            scheduled == 0 ->
                "$blocked işlem başlatılamadı: indirme izni doğrulanmadı " +
                    "(YouTube ses indirmesi bu sürümde desteklenmiyor)."
            else ->
                "$scheduled işlem başlatıldı, $blocked işlem indirme izni doğrulanmadığı için başlatılamadı."
        }
}

/**
 * Kuyruk işlem motoru: bekleyen işlemleri WorkManager'a planlar, duraklatır ve sürdürür.
 *
 * İndirme izni doğrulanmayan kaynaklar (YouTube ses indirmesi) **planlanmaz**; bunun yerine
 * açıklayıcı hata mesajıyla `FAILED` olarak işaretlenir. Böylece işlem sonsuza kadar
 * "%0 Bekleyen" durumunda kalmaz.
 */
class QueueEngine(
    private val repository: QueueRepository,
    private val scheduler: QueueWorkScheduler,
    private val permissionPolicy: AudioSourcePermissionPolicy,
) {

    /** Bekleyen ve duraklatılmış tüm işlemleri başlatır. */
    suspend fun startPending(): QueueStartResult =
        startItems(
            repository.observeItems().value
                .filter { it.canStart }
                .map { it.id },
        )

    /** Verilen işlem kimliklerini başlatır. Aynı işlem ikinci kez planlanmaz. */
    suspend fun startItems(itemIds: List<String>): QueueStartResult {
        var scheduled = 0
        var blocked = 0
        var skipped = 0

        itemIds.distinct().forEach { id ->
            val item = repository.getById(id)
            if (item == null) {
                skipped += 1
                return@forEach
            }
            if (!item.canStart) {
                skipped += 1
                return@forEach
            }
            if (!permissionPolicy.canSchedule(item)) {
                repository.setStatus(
                    id = id,
                    status = QueueItemStatus.FAILED,
                    progress = item.progress,
                    errorMessage = permissionPolicy.blockedReason(item),
                )
                blocked += 1
                return@forEach
            }
            if (scheduler.schedule(item)) {
                repository.setStatus(
                    id = id,
                    status = QueueItemStatus.WAITING,
                    progress = item.progress,
                    errorMessage = null,
                )
                scheduled += 1
            } else {
                repository.setStatus(
                    id = id,
                    status = QueueItemStatus.FAILED,
                    progress = item.progress,
                    errorMessage = "İşlem planlanamadı: WorkManager isteği reddedildi.",
                )
                blocked += 1
            }
        }

        return QueueStartResult(scheduled = scheduled, blocked = blocked, skipped = skipped)
    }

    /** Tek bir işlemin planlanmış çalışmasını iptal eder (ör. kuyruktan silmeden önce). */
    fun cancel(itemId: String) {
        scheduler.cancel(itemId)
    }

    /** Çalışan ve sırada bekleyen işlemleri duraklatır; ilerleme korunur. */
    suspend fun pauseRunning(): Int {
        val candidates = repository.observeItems().value
            .filter { it.status == QueueItemStatus.RUNNING || it.status == QueueItemStatus.WAITING }
        candidates.forEach { item ->
            scheduler.cancel(item.id)
            repository.setStatus(
                id = item.id,
                status = QueueItemStatus.PAUSED,
                progress = item.progress,
                errorMessage = "İşlem duraklatıldı.",
            )
        }
        return candidates.size
    }

    /** Duraklatılmış işlemleri yeniden başlatır. */
    suspend fun resumePaused(): QueueStartResult =
        startItems(
            repository.observeItems().value
                .filter { it.status == QueueItemStatus.PAUSED }
                .map { it.id },
        )

    /**
     * Uygulama kapanırken yarıda kalan işlemleri kurtarır: belirli süredir güncellenmeyen
     * `RUNNING`/`WAITING` satırlar `PAUSED` durumuna alınır ve "Devam et" ile sürdürülebilir.
     * WorkManager işi gerçekten çalışıyorsa ilerleme yazmaya devam ettiği için bu satırlar eski sayılmaz.
     */
    suspend fun recoverInterrupted(
        nowMillis: Long = System.currentTimeMillis(),
        staleAfterMillis: Long = DEFAULT_STALE_AFTER_MILLIS,
    ): Int {
        val stale = repository.observeItems().value.filter { item ->
            (item.status == QueueItemStatus.RUNNING || item.status == QueueItemStatus.WAITING) &&
                nowMillis - item.updatedAtMillis >= staleAfterMillis
        }
        stale.forEach { item ->
            repository.setStatus(
                id = item.id,
                status = QueueItemStatus.PAUSED,
                progress = item.progress,
                errorMessage = "İşlem kesintiye uğradı (uygulama kapandı). Devam et ile sürdürebilirsiniz.",
            )
        }
        return stale.size
    }

    companion object {
        const val DEFAULT_STALE_AFTER_MILLIS = 120_000L
    }
}
