package com.ozzkkk.mp3topluindirici.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueItemDao {

    @Query("SELECT * FROM queue_items ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM queue_items")
    suspend fun getAll(): List<QueueItemEntity>

    @Query("SELECT * FROM queue_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): QueueItemEntity?

    @Query("SELECT * FROM queue_items WHERE status IN ('PLANNED', 'WAITING') ORDER BY createdAtMillis ASC")
    suspend fun getPending(): List<QueueItemEntity>

    @Upsert
    suspend fun upsert(item: QueueItemEntity)

    @Upsert
    suspend fun upsertAll(items: List<QueueItemEntity>)

    @Query(
        "UPDATE queue_items SET status = :status, progress = :progress, " +
            "errorMessage = :errorMessage, updatedAtMillis = :updatedAtMillis WHERE id = :id",
    )
    suspend fun updateState(
        id: String,
        status: String,
        progress: Int,
        errorMessage: String?,
        updatedAtMillis: Long,
    )

    @Query(
        "UPDATE queue_items SET status = 'PLANNED', progress = 0, errorMessage = NULL, " +
            "retryCount = retryCount + 1, updatedAtMillis = :updatedAtMillis WHERE id = :id",
    )
    suspend fun markForRetry(id: String, updatedAtMillis: Long)

    /**
     * İşlemi çalıştırmak üzere atomik olarak sahiplenir. Etkilenen satır sayısı 0 ise
     * işlem başka bir çalıştırma tarafından alınmış (veya bitmiş) demektir.
     */
    @Query(
        "UPDATE queue_items SET status = 'RUNNING', progress = 0, errorMessage = NULL, " +
            "updatedAtMillis = :updatedAtMillis " +
            "WHERE id = :id AND status IN ('PLANNED', 'WAITING', 'PAUSED')",
    )
    suspend fun claimForRun(id: String, updatedAtMillis: Long): Int

    @Query(
        "UPDATE queue_items SET status = 'WAITING', errorMessage = :errorMessage, " +
            "retryCount = retryCount + 1, updatedAtMillis = :updatedAtMillis WHERE id = :id",
    )
    suspend fun markRetryScheduled(id: String, errorMessage: String, updatedAtMillis: Long)

    @Query("DELETE FROM queue_items WHERE id = :id")
    suspend fun delete(id: String)
}
