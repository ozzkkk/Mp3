package com.ozzkkk.mp3topluindirici.ui.feature

import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.model.QueueStatusFilter

/** Süreyi mm:ss veya h:mm:ss biçiminde gösterir. */
fun formatDuration(durationMillis: Long): String {
    if (durationMillis <= 0) return "--:--"
    val totalSeconds = durationMillis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

fun statusLabel(status: QueueItemStatus): String = when (status) {
    QueueItemStatus.PLANNED, QueueItemStatus.WAITING -> "Bekleyen"
    QueueItemStatus.RUNNING -> "İşlenen"
    QueueItemStatus.COMPLETED -> "Tamamlandı"
    QueueItemStatus.FAILED -> "Başarısız"
    QueueItemStatus.PAUSED -> "Duraklatıldı"
}

fun filterLabel(filter: QueueStatusFilter): String = when (filter) {
    QueueStatusFilter.ALL -> "Tümü"
    QueueStatusFilter.PENDING -> "Bekleyen"
    QueueStatusFilter.RUNNING -> "İşlenen"
    QueueStatusFilter.COMPLETED -> "Tamamlandı"
    QueueStatusFilter.FAILED -> "Başarısız"
}
