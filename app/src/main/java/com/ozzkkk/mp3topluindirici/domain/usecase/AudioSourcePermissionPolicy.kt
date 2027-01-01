package com.ozzkkk.mp3topluindirici.domain.usecase

import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import java.net.URI

/** Ses kaynağının indirme izni durumu. */
enum class DownloadPermission { GRANTED, UNVERIFIED }

/** Kuyruk işleminin kaynak türü. */
enum class AudioSourceKind { YOUTUBE, PERMITTED_DIRECT, LOCAL_FILE }

/**
 * Ses indirme altyapısı için izin politikası.
 *
 * YouTube kısıtlamaları veya DRM koruması asla aşılmaz. İzin yalnızca şu durumlarda verilir:
 * - [AudioSourceKind.LOCAL_FILE]: kullanıcının kendi cihazındaki ses dosyası (açık kullanıcı izni).
 * - [AudioSourceKind.PERMITTED_DIRECT]: kullanıcının açıkça eklediği, uzantısı `mp3`/`m4a`/`wav`/`ogg`
 *   olan doğrudan HTTP(S) ses dosyası bağlantısı (YouTube ve benzeri platform adresleri hariç).
 * YouTube linkleri hiçbir zaman indirme izni almaz; ses indirme motoru onları işlemez.
 */
class AudioSourcePermissionPolicy {

    fun kindOf(kind: QueueItemKind, sourceUrl: String?): AudioSourceKind = when {
        kind == QueueItemKind.LOCAL_CONVERSION -> AudioSourceKind.LOCAL_FILE
        isYouTubeUrl(sourceUrl) -> AudioSourceKind.YOUTUBE
        kind == QueueItemKind.DIRECT_AUDIO -> AudioSourceKind.PERMITTED_DIRECT
        else -> AudioSourceKind.PERMITTED_DIRECT
    }

    /** İndirme izni yalnızca açıkça izinli kaynak türleri için verilir. */
    fun permissionFor(kind: AudioSourceKind, sourceUrl: String?): DownloadPermission = when (kind) {
        // Kullanıcının kendi dosyası: dosya seçimi açık izin sayılır, ağdan indirme yapılmaz.
        AudioSourceKind.LOCAL_FILE -> DownloadPermission.GRANTED
        // YouTube: kısıt/DRM aşımı yok; indirme izni asla doğrulanmış sayılmaz.
        AudioSourceKind.YOUTUBE -> DownloadPermission.UNVERIFIED
        // Doğrudan bağlantı: yalnızca uzantısı tanınan bir ses dosyası ve YouTube dışı adres ise izinli.
        AudioSourceKind.PERMITTED_DIRECT -> {
            if (isPermittedDirectAudioUrl(sourceUrl)) {
                DownloadPermission.GRANTED
            } else {
                DownloadPermission.UNVERIFIED
            }
        }
    }

    /** İzin verilmeyen kaynak için kullanıcıya gösterilecek açıklama. */
    fun blockedReason(item: QueueItem): String {
        val kind = kindOf(item.kind, item.sourceUrl)
        return when (kind) {
            AudioSourceKind.YOUTUBE ->
                "YouTube ses indirmesi bu sürümde desteklenmiyor: indirme izni doğrulanmadığı için " +
                    "işlem başlatılmadı (kısıt/DRM aşımı yapılmaz)."
            AudioSourceKind.PERMITTED_DIRECT ->
                "Bu bağlantının indirme izni doğrulanmadı. Yalnızca http(s) ile erişilen ve uzantısı " +
                    "mp3/m4a/wav/ogg olan doğrudan ses dosyaları indirilebilir."
            AudioSourceKind.LOCAL_FILE ->
                "Yerel dosya kaynağı bulunamadı. İşlem için geçerli bir dosya yolu gerekir."
        }
    }

    fun canDownload(kind: AudioSourceKind, permission: DownloadPermission): Boolean =
        kind != AudioSourceKind.YOUTUBE && permission == DownloadPermission.GRANTED

    /** Arka plan kuyruğuna iş ekleme yetkisi (yalnızca izinli kaynaklar). */
    fun canSchedule(item: QueueItem): Boolean {
        val kind = kindOf(item.kind, item.sourceUrl)
        return canDownload(kind, permissionFor(kind, item.sourceUrl))
    }

    private fun isYouTubeUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (PlaylistUrlParser.extractPlaylistId(url) != null) return true
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return host in YOUTUBE_HOSTS
    }

    /** Uzantısı tanınan, YouTube dışı doğrudan HTTP(S) ses bağlantısı mı? */
    fun isPermittedDirectAudioUrl(sourceUrl: String?): Boolean {
        if (sourceUrl.isNullOrBlank()) return false
        if (isYouTubeUrl(sourceUrl)) return false
        val uri = runCatching { URI(sourceUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) return false
        return AudioFileFormat.fromUrl(sourceUrl) != null
    }

    private companion object {
        val YOUTUBE_HOSTS = setOf(
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "music.youtube.com",
            "youtu.be",
            "www.youtube-nocookie.com",
        )
    }
}
