package com.ozzkkk.mp3topluindirici.data.local

import com.ozzkkk.mp3topluindirici.data.repository.QueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** Kuyruk durumunu Room veritabanında kalıcı olarak saklayan repository. */
class RoomQueueRepository(
    private val dao: QueueItemDao,
    scope: CoroutineScope,
) : QueueRepository {

    private val itemsState: StateFlow<List<QueueItem>> = dao.observeAll()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override fun observeItems(): StateFlow<List<QueueItem>> = itemsState

    override suspend fun getById(id: String): QueueItem? = withContext(Dispatchers.IO) {
        dao.getById(id)?.toDomain()
    }

    override suspend fun claimForRun(id: String): Boolean = withContext(Dispatchers.IO) {
        dao.claimForRun(id, System.currentTimeMillis()) > 0
    }

    override suspend fun enqueue(item: QueueItem) = withContext(Dispatchers.IO) {
        val existing = dao.getAll()
        val duplicate = existing.any { stored ->
            (item.videoId != null && stored.videoId == item.videoId) ||
                (item.sourceUrl != null && stored.sourceUrl == item.sourceUrl)
        }
        if (!duplicate) {
            val now = System.currentTimeMillis()
            dao.upsert(
                item.copy(
                    createdAtMillis = item.createdAtMillis.takeIf { it > 0 } ?: now,
                    updatedAtMillis = now,
                ).toEntity(),
            )
        }
    }

    override suspend fun enqueueAll(items: List<QueueItem>) = withContext(Dispatchers.IO) {
        val existing = dao.getAll()
        val knownVideoIds = existing.mapNotNull { it.videoId }.toMutableSet()
        val knownUrls = existing.mapNotNull { it.sourceUrl }.toMutableSet()
        val now = System.currentTimeMillis()
        val newEntities = mutableListOf<QueueItemEntity>()
        items.forEach { item ->
            val isDuplicate = (item.videoId != null && item.videoId in knownVideoIds) ||
                (item.sourceUrl != null && item.sourceUrl in knownUrls)
            if (!isDuplicate) {
                val entity = item.copy(
                    createdAtMillis = item.createdAtMillis.takeIf { it > 0 } ?: now,
                    updatedAtMillis = now,
                ).toEntity()
                newEntities += entity
                entity.videoId?.let { knownVideoIds += it }
                entity.sourceUrl?.let { knownUrls += it }
            }
        }
        if (newEntities.isNotEmpty()) dao.upsertAll(newEntities)
    }

    override suspend fun updateProgress(id: String, progress: Int) = withContext(Dispatchers.IO) {
        val current = dao.getById(id) ?: return@withContext
        dao.updateState(
            id = id,
            status = current.status,
            progress = progress.coerceIn(0, 100),
            errorMessage = current.errorMessage,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun setStatus(
        id: String,
        status: QueueItemStatus,
        progress: Int,
        errorMessage: String?,
    ) = withContext(Dispatchers.IO) {
        dao.updateState(
            id = id,
            status = status.name,
            progress = progress.coerceIn(0, 100),
            errorMessage = errorMessage,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    override suspend fun retry(id: String) = withContext(Dispatchers.IO) {
        val current = dao.getById(id) ?: return@withContext
        if (current.status == QueueItemStatus.FAILED.name) {
            dao.markForRetry(id, System.currentTimeMillis())
        }
    }

    override suspend fun markRetryScheduled(id: String, errorMessage: String) =
        withContext(Dispatchers.IO) {
            dao.markRetryScheduled(id, errorMessage, System.currentTimeMillis())
        }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        dao.delete(id)
    }
}
