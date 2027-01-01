package com.ozzkkk.mp3topluindirici.domain.usecase

import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import java.net.URI

/** Doğrudan ses bağlantısı doğrulama hataları. */
enum class DirectAudioUrlError {
    EMPTY,
    INVALID_SCHEME,
    YOUTUBE_NOT_ALLOWED,
    UNSUPPORTED_FORMAT,
}

/** Doğrulanmış doğrudan ses bağlantısı. */
data class DirectAudioLink(
    val url: String,
    val format: AudioFileFormat,
    val suggestedFileName: String,
)

sealed interface DirectAudioUrlValidation {
    data class Valid(val link: DirectAudioLink) : DirectAudioUrlValidation
    data class Invalid(val error: DirectAudioUrlError) : DirectAudioUrlValidation
}

/**
 * HTTP/HTTPS üzerinden doğrudan indirilebilen ses bağlantılarını doğrular.
 *
 * - Yalnızca `http`/`https` şemaları kabul edilir.
 * - YouTube adresleri **reddedilir**: liste okuma ayrıdır, ses indirme YouTube için desteklenmez.
 * - Dosya biçimi `mp3`, `m4a`, `wav` veya `ogg` olmalıdır.
 */
class ValidateDirectAudioUrlUseCase {

    operator fun invoke(rawUrl: String): DirectAudioUrlValidation {
        val url = rawUrl.trim()
        if (url.isEmpty()) return DirectAudioUrlValidation.Invalid(DirectAudioUrlError.EMPTY)

        val uri = runCatching { URI(url) }.getOrNull()
            ?: return DirectAudioUrlValidation.Invalid(DirectAudioUrlError.INVALID_SCHEME)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            return DirectAudioUrlValidation.Invalid(DirectAudioUrlError.INVALID_SCHEME)
        }
        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) {
            return DirectAudioUrlValidation.Invalid(DirectAudioUrlError.INVALID_SCHEME)
        }
        if (host in YOUTUBE_HOSTS) {
            return DirectAudioUrlValidation.Invalid(DirectAudioUrlError.YOUTUBE_NOT_ALLOWED)
        }
        val format = AudioFileFormat.fromUrl(url)
            ?: return DirectAudioUrlValidation.Invalid(DirectAudioUrlError.UNSUPPORTED_FORMAT)

        val fileName = uri.path
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: "ses.${format.extension}"

        return DirectAudioUrlValidation.Valid(
            DirectAudioLink(url = url, format = format, suggestedFileName = fileName),
        )
    }

    companion object {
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
