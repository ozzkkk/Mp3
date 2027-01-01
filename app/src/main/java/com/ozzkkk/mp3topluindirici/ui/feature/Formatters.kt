package com.ozzkkk.mp3topluindirici.ui.feature

import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.model.QueueStatusFilter
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlError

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

/**
 * Dosya boyutunu okunabilir biçimde gösterir (ör. `3,4 MB`).
 * Sunucu/MediaStore boyut bildirmediyse `—` döner; hiçbir değer uydurulmaz.
 */
fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "—"
    if (bytes < 1024L) return "$bytes B"
    val kilobytes = bytes / 1024L
    if (kilobytes < 1024L) return "$kilobytes KB"
    val megabytesTenths = (bytes * 10L) / (1024L * 1024L)
    if (megabytesTenths < 10_240L) return "${megabytesTenths / 10},${megabytesTenths % 10} MB"
    val gigabytesTenths = (bytes * 10L) / (1024L * 1024L * 1024L)
    return "${gigabytesTenths / 10},${gigabytesTenths % 10} GB"
}

/** Doğrudan ses bağlantısı doğrulama hatalarının Türkçe açıklamaları. */
fun directAudioErrorMessage(error: DirectAudioUrlError): String = when (error) {
    DirectAudioUrlError.EMPTY -> "Bir ses dosyası bağlantısı girin."
    DirectAudioUrlError.INVALID_SCHEME -> "Bağlantı http:// veya https:// ile başlamalıdır."
    DirectAudioUrlError.YOUTUBE_NOT_ALLOWED ->
        "YouTube adresleri ses indirmesi için kullanılamaz. Liste okumak için YouTube ekranını kullanın."
    DirectAudioUrlError.UNSUPPORTED_FORMAT ->
        "Yalnızca mp3, m4a, wav ve ogg uzantılı doğrudan ses bağlantıları desteklenir."
}
