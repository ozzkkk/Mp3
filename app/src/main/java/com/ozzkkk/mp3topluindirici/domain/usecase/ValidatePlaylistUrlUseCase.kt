package com.ozzkkk.mp3topluindirici.domain.usecase

import com.ozzkkk.mp3topluindirici.domain.model.PlaylistLink
import java.net.URI
import java.net.URLDecoder

/** Bağlantı doğrulama hata sebepleri (arayüzde Türkçe mesaja çevrilir). */
enum class PlaylistUrlError {
    EMPTY,
    INVALID_SCHEME,
    UNSUPPORTED_HOST,
    MISSING_PLAYLIST_ID,
}

sealed interface PlaylistUrlValidation {
    data class Valid(val link: PlaylistLink) : PlaylistUrlValidation
    data class Invalid(val error: PlaylistUrlError) : PlaylistUrlValidation
}

/**
 * YouTube liste bağlantısını biçim açısından doğrular.
 *
 * Bu aşamada ağ isteği yapılmaz; yalnızca URL yapısı kontrol edilir.
 * Gerçek liste okuma işlemi sonraki aşamada eklenecektir.
 */
class ValidatePlaylistUrlUseCase {

    operator fun invoke(rawUrl: String): PlaylistUrlValidation {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return PlaylistUrlValidation.Invalid(PlaylistUrlError.EMPTY)

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return PlaylistUrlValidation.Invalid(PlaylistUrlError.INVALID_SCHEME)

        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return PlaylistUrlValidation.Invalid(PlaylistUrlError.INVALID_SCHEME)
        }

        val host = uri.host?.lowercase()
        val isYouTubeHost = host in YOUTUBE_HOSTS
        if (!isYouTubeHost) {
            return PlaylistUrlValidation.Invalid(PlaylistUrlError.UNSUPPORTED_HOST)
        }

        val playlistId = queryParameters(uri.rawQuery)["list"]?.trim()
        if (playlistId.isNullOrEmpty()) {
            return PlaylistUrlValidation.Invalid(PlaylistUrlError.MISSING_PLAYLIST_ID)
        }

        return PlaylistUrlValidation.Valid(PlaylistLink(url = trimmed))
    }

    private fun queryParameters(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        return rawQuery.split('&').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val key = runCatching { URLDecoder.decode(parts[0], Charsets.UTF_8.name()) }
                .getOrDefault(parts[0])
            val value = runCatching { URLDecoder.decode(parts[1], Charsets.UTF_8.name()) }
                .getOrDefault(parts[1])
            key to value
        }.toMap()
    }

    private companion object {
        val YOUTUBE_HOSTS = setOf(
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "music.youtube.com",
            "www.youtube-nocookie.com",
        )
    }
}
