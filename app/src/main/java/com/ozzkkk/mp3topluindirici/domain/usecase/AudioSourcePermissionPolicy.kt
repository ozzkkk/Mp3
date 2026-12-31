package com.ozzkkk.mp3topluindirici.domain.usecase

import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind

/** Ses kaynağının indirme izni durumu. */
enum class DownloadPermission { GRANTED, UNVERIFIED }

/** Kuyruk işleminin kaynak türü. */
enum class AudioSourceKind { YOUTUBE, PERMITTED_DIRECT, LOCAL_FILE }

/**
 * Ses indirme altyapısı için izin politikası.
 *
 * YouTube kısıtlamaları veya DRM koruması asla aşılmaz; yalnızca indirme izni
 * açıkça doğrulanmış kaynaklar (ör. lisanslı doğrudan ses dosyaları) işlenebilir.
 * 2. aşamada gerçek ses indirme motoru bulunmadığından hiçbir kaynak indirilmez.
 */
class AudioSourcePermissionPolicy {

    fun kindOf(kind: QueueItemKind, sourceUrl: String?): AudioSourceKind = when {
        kind == QueueItemKind.LOCAL_CONVERSION -> AudioSourceKind.LOCAL_FILE
        isYouTubeUrl(sourceUrl) -> AudioSourceKind.YOUTUBE
        else -> AudioSourceKind.PERMITTED_DIRECT
    }

    /** 2. aşamada hiçbir kaynak için indirme izni onaylanmış değildir. */
    fun permissionFor(kind: AudioSourceKind, sourceUrl: String?): DownloadPermission =
        DownloadPermission.UNVERIFIED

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
