package com.ozzkkk.mp3topluindirici.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus

/** Room veritabanında saklanan kuyruk işlemi kaydı. */
@Entity(tableName = "queue_items")
data class QueueItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceUrl: String?,
    val kind: String,
    val status: String,
    val channelTitle: String?,
    val thumbnailUrl: String?,
    val durationMillis: Long,
    val videoId: String?,
    val progress: Int,
    val errorMessage: String?,
    val retryCount: Int,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

fun QueueItemEntity.toDomain(): QueueItem = QueueItem(
    id = id,
    title = title,
    sourceUrl = sourceUrl,
    kind = runCatching { QueueItemKind.valueOf(kind) }.getOrDefault(QueueItemKind.PLAYLIST),
    status = runCatching { QueueItemStatus.valueOf(status) }
        .getOrDefault(QueueItemStatus.PLANNED),
    channelTitle = channelTitle,
    thumbnailUrl = thumbnailUrl,
    durationMillis = durationMillis,
    videoId = videoId,
    progress = progress,
    errorMessage = errorMessage,
    retryCount = retryCount,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
)

fun QueueItem.toEntity(): QueueItemEntity = QueueItemEntity(
    id = id,
    title = title,
    sourceUrl = sourceUrl,
    kind = kind.name,
    status = status.name,
    channelTitle = channelTitle,
    thumbnailUrl = thumbnailUrl,
    durationMillis = durationMillis,
    videoId = videoId,
    progress = progress,
    errorMessage = errorMessage,
    retryCount = retryCount,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
)
