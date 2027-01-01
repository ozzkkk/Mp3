package com.ozzkkk.mp3topluindirici.domain.usecase

import java.net.URI
import java.net.URLDecoder

/** YouTube bağlantısından oynatma listesi kimliğini (`list` parametresi) çıkarır. */
object PlaylistUrlParser {

    fun extractPlaylistId(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        if (host !in YOUTUBE_HOSTS) return null
        return parseQuery(uri.rawQuery)["list"]?.takeIf { it.isNotBlank() }
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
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

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "www.youtube-nocookie.com",
    )
}
