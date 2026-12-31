package com.ozzkkk.mp3topluindirici.data.remote.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * YouTube Data API anahtarının taşındığı başlık adı.
 * Anahtar URL sorgusuna eklenmez; böylece log, hata metni veya ağ kaydında görünmez.
 */
const val YOUTUBE_API_KEY_HEADER = "X-Goog-Api-Key"

/** Test edilebilirlik için HTTP katmanı sözleşmesi. */
interface YouTubeApiService {
    suspend fun get(
        endpoint: String,
        query: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
    ): String
}

class YouTubeApiException(
    val statusCode: Int,
    message: String,
) : IOException("YouTube Data API hatası ($statusCode): $message")

/** Yalnızca YouTube Data API v3 meta veri uç noktalarını çağırır; ses indirmez. */
class HttpYouTubeApiService(
    private val baseUrl: String = "https://www.googleapis.com/youtube/v3/",
) : YouTubeApiService {

    override suspend fun get(
        endpoint: String,
        query: Map<String, String>,
        headers: Map<String, String>,
    ): String = withContext(Dispatchers.IO) {
        val encodedQuery = query.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val connection = (URL(baseUrl + endpoint + "?" + encodedQuery).openConnection()
            as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw YouTubeApiException(code, redact(body.take(300), headers))
            }
            body
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    /**
     * Sunucu gövdesinde bir başlık değeri (ör. API anahtarı) yansıtılırsa maskeler.
     * Böylece hata mesajları kullanıcıya veya loglara anahtar sızdırmaz.
     */
    internal fun redact(text: String, headers: Map<String, String>): String {
        var result = text
        headers.values
            .filter { it.isNotBlank() && it.length >= 6 }
            .forEach { secret -> result = result.replace(secret, MASK) }
        return result
    }

    private companion object {
        const val MASK = "***"
    }
}
