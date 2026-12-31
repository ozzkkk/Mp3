package com.ozzkkk.mp3topluindirici.domain.model

/** Uygulama görünüm tercihi. */
enum class AppThemeMode { SYSTEM, LIGHT, DARK }

/** YouTube liste bağlantısından oluşturulan taslak kayıt (1. aşama: yalnızca arayüz). */
data class PlaylistLink(
    val url: String,
    val addedAtMillis: Long = 0L,
)

/** Kuyrukta bekleyen bir işlemin türü. */
enum class QueueItemKind { PLAYLIST, LOCAL_CONVERSION, AUDIO_EDIT }

/** Kuyruk işleminin durumu; ileride indirme motoru bu durumları güncelleyecektir. */
enum class QueueItemStatus { PLANNED, WAITING, RUNNING, COMPLETED, FAILED }

data class QueueItem(
    val id: String,
    val title: String,
    val sourceUrl: String? = null,
    val kind: QueueItemKind = QueueItemKind.PLAYLIST,
    val status: QueueItemStatus = QueueItemStatus.PLANNED,
)

/** Cihazdaki yerel ses dosyası (1. aşamada boş liste). */
data class LocalAudioFile(
    val id: String,
    val displayName: String,
    val durationMillis: Long = 0L,
)

/** Tamamlanmış indirme çıktısı (1. aşamada boş liste). */
data class DownloadedAudio(
    val id: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
)

enum class AudioFormat(val label: String) {
    MP3("MP3"),
    M4A("M4A"),
    OGG("OGG"),
    WAV("WAV"),
}

enum class AudioQuality(val label: String, val bitrateKbps: Int) {
    LOW("Düşük · 128 kbps", 128),
    MEDIUM("Orta · 192 kbps", 192),
    HIGH("Yüksek · 320 kbps", 320),
}

/** Ses dönüştürme ve düzenleme tercihleri; sonraki aşamaların motoruna aktarılacak. */
data class AudioSettings(
    val outputFormat: AudioFormat = AudioFormat.MP3,
    val quality: AudioQuality = AudioQuality.HIGH,
    val normalizeVolume: Boolean = true,
    val overwriteExisting: Boolean = false,
)
