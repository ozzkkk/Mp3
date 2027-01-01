package com.ozzkkk.mp3topluindirici.data.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/** İndirme hatası; yeniden denemeye uygun olup olmadığını taşır. */
class AudioDownloadException(
    message: String,
    val retryable: Boolean,
    cause: Throwable? = null,
) : Exception(message, cause)

/** İndirme ilerlemesi (gerçek bayt sayıları). */
data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
) {
    val percent: Int
        get() = if (totalBytes <= 0L) 0 else ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
}

/** Tamamlanmış indirme sonucu. */
data class DownloadResult(
    val file: File,
    val totalBytes: Long,
    val contentType: String?,
    val resumed: Boolean,
)

/** Doğrudan HTTP(S) ses indirme sözleşmesi (test edilebilirlik için arayüz). */
interface AudioDownloader {
    /**
     * [targetFile] dosyasına indirir. Dosya zaten varsa ve sunucu `Range` destekliyorsa
     * indirme kaldığı yerden sürdürülür (büyük dosyalarda ağ kesintisi sonrası tekrar baştan indirilmez).
     */
    suspend fun download(
        url: String,
        targetFile: File,
        onProgress: suspend (DownloadProgress) -> Unit,
    ): DownloadResult
}

/**
 * `HttpURLConnection` ile akış halinde indirir.
 *
 * - Bellek kullanımı sabittir: dosya 64 KB'lık tamponlarla doğrudan diske yazılır, tüm içerik
 *   belleğe alınmaz.
 * - İlerleme, sunucunun bildirdiği `Content-Length` üzerinden **gerçek** bayt oranıyla hesaplanır.
 * - 408/429/5xx ve giriş-çıkış hataları yeniden denenebilir; 4xx istemci hataları kalıcıdır.
 */
class HttpAudioDownloader(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 20_000,
    private val chunkSize: Int = 64 * 1024,
    private val userAgent: String = "Mp3TopluIndirici/1.0 (Android)",
) : AudioDownloader {

    override suspend fun download(
        url: String,
        targetFile: File,
        onProgress: suspend (DownloadProgress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val existingBytes = targetFile.takeIf { it.isFile }?.length() ?: 0L
        val connection = openConnection(url, existingBytes)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val retryable = code == 408 || code == 429 || code >= 500
                throw AudioDownloadException(
                    message = "Sunucu hatası ($code). ${if (retryable) "Yeniden denenecek." else "İstek reddedildi."}",
                    retryable = retryable,
                )
            }

            val resumed = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            val contentLength = connection.contentLengthLong.takeIf { it > 0 } ?: -1L
            val totalBytes = if (resumed && contentLength > 0) existingBytes + contentLength else contentLength
            val contentType = connection.contentType

            val startBytes = if (resumed) existingBytes else 0L
            var writtenBytes = startBytes
            onProgress(DownloadProgress(writtenBytes, totalBytes))

            val buffer = ByteArray(chunkSize)
            var lastReportedPercent = -1

            try {
                connection.inputStream.use { input ->
                    RandomAccessFile(targetFile, if (resumed) "rw" else "rw").use { output ->
                        if (!resumed) output.setLength(0L)
                        output.seek(startBytes)
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            writtenBytes += read
                            val progress = DownloadProgress(writtenBytes, totalBytes)
                            if (progress.percent != lastReportedPercent) {
                                lastReportedPercent = progress.percent
                                onProgress(progress)
                            }
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                throw AudioDownloadException(
                    message = "İndirme kesildi: ${error.message ?: "bağlantı hatası"}. Yeniden denenecek.",
                    retryable = true,
                    cause = error,
                )
            }

            if (totalBytes > 0 && targetFile.length() < totalBytes) {
                throw AudioDownloadException(
                    message = "İndirme tamamlanmadı (${targetFile.length()}/$totalBytes bayt). Yeniden denenecek.",
                    retryable = true,
                )
            }

            onProgress(DownloadProgress(targetFile.length(), targetFile.length().coerceAtLeast(totalBytes)))
            DownloadResult(
                file = targetFile,
                totalBytes = targetFile.length(),
                contentType = contentType,
                resumed = resumed,
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(url: String, existingBytes: Long): HttpURLConnection {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection)
        } catch (error: IOException) {
            throw AudioDownloadException(
                message = "Bağlantı kurulamadı: ${error.message ?: "adres geçersiz"}",
                retryable = true,
                cause = error,
            )
        }
        connection.requestMethod = "GET"
        connection.connectTimeout = connectTimeoutMillis
        connection.readTimeout = readTimeoutMillis
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", userAgent)
        connection.setRequestProperty("Accept", "audio/*,application/octet-stream,*/*")
        if (existingBytes > 0L) {
            connection.setRequestProperty("Range", "bytes=$existingBytes-")
        }
        return connection
    }
}
