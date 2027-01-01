package com.ozzkkk.mp3topluindirici.domain.model

/** Uygulama görünüm tercihi. */
enum class AppThemeMode { SYSTEM, LIGHT, DARK }

/** YouTube liste bağlantısından oluşturulan taslak kayıt (1. aşama: yalnızca arayüz). */
data class PlaylistLink(
    val url: String,
    val addedAtMillis: Long = 0L,
)

/** Kuyrukta bekleyen bir işlemin türü. */
enum class QueueItemKind {
    /** YouTube listesi bağlantısı (yalnızca liste okuma; ses indirme desteklenmez). */
    PLAYLIST,

    /** İzinli doğrudan ses dosyası bağlantısı (HTTP/HTTPS). */
    DIRECT_AUDIO,

    /** Cihazdaki yerel ses dosyası üzerinde işlem. */
    LOCAL_CONVERSION,

    AUDIO_EDIT,
}

/** Kuyruk işleminin durumu; kuyruk motoru bu durumları günceller. */
enum class QueueItemStatus {
    /** Kuyruğa eklendi, henüz planlanmadı. */
    PLANNED,

    /** WorkManager'a planlandı, çalışmayı bekliyor. */
    WAITING,

    /** Şu anda işleniyor. */
    RUNNING,

    /** Tamamlandı. */
    COMPLETED,

    /** Başarısız (neden `errorMessage` alanında). */
    FAILED,

    /** Kullanıcı duraklattı; "Devam et" ile sürdürülebilir. */
    PAUSED,
}

/** Kuyruk ekranındaki durum filtreleri. */
enum class QueueStatusFilter { ALL, PENDING, RUNNING, COMPLETED, FAILED }

data class QueueItem(
    val id: String,
    val title: String,
    val sourceUrl: String? = null,
    val kind: QueueItemKind = QueueItemKind.PLAYLIST,
    val status: QueueItemStatus = QueueItemStatus.PLANNED,
    val channelTitle: String? = null,
    val thumbnailUrl: String? = null,
    val durationMillis: Long = 0L,
    val videoId: String? = null,
    val progress: Int = 0,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    val isPending: Boolean
        get() = status == QueueItemStatus.PLANNED || status == QueueItemStatus.WAITING

    val isRunning: Boolean
        get() = status == QueueItemStatus.RUNNING

    /**
     * Yalnızca hiç planlanmamış (`PLANNED`) veya duraklatılmış (`PAUSED`) işlemler başlatılabilir.
     * `WAITING` zaten WorkManager'a planlanmıştır; ikinci kez planlanmaz (çift çalıştırma koruması).
     */
    val canStart: Boolean
        get() = status == QueueItemStatus.PLANNED || status == QueueItemStatus.PAUSED
}

/** Cihazdaki yerel ses dosyası (1. aşamada boş liste). */
data class LocalAudioFile(
    val id: String,
    val displayName: String,
    val durationMillis: Long = 0L,
)

/** Cihaz kitaplığındaki (MediaStore) gerçek indirme çıktısı. */
data class DownloadedAudio(
    val id: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
    /** Dosyayı açmak/oynatmak için içerik adresi (`content://...`); bilinmiyorsa `null`. */
    val contentUri: String? = null,
    val mimeType: String? = null,
    /** Tanınan biçim etiketi (MP3/M4A/WAV/OGG); bilinmiyorsa `null`. */
    val formatLabel: String? = null,
    /** Dosyanın kitaplıktaki klasörü/yolu. */
    val folderPath: String? = null,
    /** Kitaplığa eklenme zamanı (epoch ms); bilinmiyorsa 0. */
    val addedAtMillis: Long = 0L,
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
