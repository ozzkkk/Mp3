package com.ozzkkk.mp3topluindirici.data.download

import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Bağlantı bilgisi sorgulama hatası; yeniden denenebilirlik bilgisini taşır. */
class AudioLinkProbeException(
    message: String,
    val retryable: Boolean,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Sunucudan okunan **gerçek** bağlantı bilgileri.
 *
 * Sunucunun bildirmediği alanlar `null` kalır; hiçbir değer tahmin edilmez veya uydurulmaz.
 */
data class AudioLinkProbeResult(
    val finalUrl: String,
    val contentType: String?,
    val fileName: String?,
    val sizeBytes: Long?,
    val acceptsRanges: Boolean,
) {
    /** Biçim: önce `Content-Type`, sonra dosya adı/URL uzantısı; ikisi de yoksa `null`. */
    val format: AudioFileFormat?
        get() = AudioFileFormat.fromContentType(contentType)
            ?: AudioFileFormat.fromUrl(fileName ?: finalUrl)
}

/** Bağlantı bilgisi sorgulama sözleşmesi (test edilebilirlik için arayüz). */
interface AudioLinkProbe {
    suspend fun probe(url: String): AudioLinkProbeResult
}

/**
 * İndirme başlamadan önce bağlantıyı **gerçekten** sorgular: dosya adı, içerik türü ve
 * (sunucu bildiriyorsa) boyut okunur.
 *
 * 1. `HEAD` isteği: dosya indirilmeden `Content-Length`, `Content-Type`, `Content-Disposition`
 *    ve `Accept-Ranges` başlıkları okunur.
 * 2. `HEAD` desteklenmiyorsa (405/501) `Range: bytes=0-0` ile tek baytlık `GET` yapılır ve toplam
 *    boyut `Content-Range` başlığından okunur. Gövde belleğe alınmaz.
 *
 * Hiçbir adımda dosya indirilmez; yalnızca başlıklar okunur.
 */
class HttpAudioLinkProbe(
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 10_000,
    private val userAgent: String = "Mp3TopluIndirici/1.0 (Android)",
) : AudioLinkProbe {

    override suspend fun probe(url: String): AudioLinkProbeResult = withContext(Dispatchers.IO) {
        headProbe(url) ?: rangedGetProbe(url)
    }

    private fun headProbe(url: String): AudioLinkProbeResult? {
        val connection = openConnection(url, "HEAD")
        try {
            val code = connection.responseCode
            // Sunucu HEAD desteklemiyorsa başlıklar boş döner; aralık isteğine geçilir.
            if (code == HTTP_NOT_ALLOWED || code == HTTP_NOT_IMPLEMENTED) return null
            ensureSuccess(code)
            return connection.buildResult(
                sizeBytes = connection.contentLengthLong.takeIf { it > 0L },
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun rangedGetProbe(url: String): AudioLinkProbeResult {
        val connection = openConnection(url, "GET")
        connection.setRequestProperty("Range", "bytes=0-0")
        try {
            val code = connection.responseCode
            ensureSuccess(code)
            val partial = code == HttpURLConnection.HTTP_PARTIAL
            val totalFromRange = parseContentRangeTotal(connection.getHeaderField("Content-Range"))
            // 206 yanıtında `Content-Length` yalnızca bir bayttır; toplam boyut `Content-Range`den gelir.
            val size = if (partial) totalFromRange else connection.contentLengthLong.takeIf { it > 0L }
            // Gövde belleğe alınmaz: yalnızca tek bayt okunup bağlantı kapatılır.
            runCatching { connection.inputStream.use { it.read() } }
            return connection.buildResult(sizeBytes = size, ranged = partial)
        } finally {
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.buildResult(
        sizeBytes: Long?,
        ranged: Boolean = false,
    ): AudioLinkProbeResult {
        val acceptedRanges = getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
        return AudioLinkProbeResult(
            finalUrl = url?.toString() ?: "",
            contentType = contentType,
            fileName = getHeaderField("Content-Disposition")?.let(::parseFileName),
            sizeBytes = sizeBytes,
            acceptsRanges = ranged || acceptedRanges,
        )
    }

    private fun ensureSuccess(code: Int) {
        if (code in 200..299) return
        val retryable = code == 408 || code == 429 || code >= 500
        throw AudioLinkProbeException(
            message = when (code) {
                401, 403 -> "Sunucu bu dosyaya erişimi reddetti ($code)."
                404, 410 -> "Dosya sunucuda bulunamadı ($code)."
                else -> "Sunucu yanıtı: $code. ${if (retryable) "Bağlantı yeniden denenebilir." else "İstek reddedildi."}"
            },
            retryable = retryable,
        )
    }

    private fun openConnection(url: String, method: String): HttpURLConnection {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection)
        } catch (error: IOException) {
            throw AudioLinkProbeException(
                message = "Bağlantı kurulamadı: ${error.message ?: "adres geçersiz"}",
                retryable = true,
                cause = error,
            )
        }
        connection.requestMethod = method
        connection.connectTimeout = connectTimeoutMillis
        connection.readTimeout = readTimeoutMillis
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty("Accept", "audio/*,application/octet-stream,*/*")
        return connection
    }

    companion object {
        private const val HTTP_NOT_ALLOWED = 405
        private const val HTTP_NOT_IMPLEMENTED = 501

        /** `Content-Range: bytes 0-0/12345` başlığından toplam boyutu okur. */
        fun parseContentRangeTotal(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val totalPart = header.substringAfter('/', "").trim()
            if (totalPart.isEmpty() || totalPart == "*") return null
            return totalPart.toLongOrNull()?.takeIf { it > 0L }
        }

        /** `Content-Disposition` başlığından dosya adını okur (`filename*` ve `filename` biçimleri). */
        fun parseFileName(header: String?): String? {
            if (header.isNullOrBlank()) return null
            val extended = Regex("filename\\*\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE)
                .find(header)?.groupValues?.getOrNull(1)
                ?.trim()?.trim('"')
                ?.substringAfter("''", "")
                ?.takeIf { it.isNotBlank() }
            if (extended != null) {
                return runCatching { java.net.URLDecoder.decode(extended, "UTF-8") }
                    .getOrDefault(extended)
                    .substringAfterLast('/')
                    .takeIf { it.isNotBlank() }
            }
            val plain = Regex("filename\\s*=\\s*(\"([^\"]*)\"|[^;]+)", RegexOption.IGNORE_CASE)
                .find(header)?.let { match ->
                    match.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
                        ?: match.groupValues.getOrNull(1)?.trim()?.trim('"')
                }
            return plain?.trim()?.takeIf { it.isNotBlank() }?.substringAfterLast('/')
        }
    }
}
