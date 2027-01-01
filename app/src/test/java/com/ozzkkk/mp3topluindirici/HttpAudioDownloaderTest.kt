package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.AudioDownloadException
import com.ozzkkk.mp3topluindirici.data.download.DownloadProgress
import com.ozzkkk.mp3topluindirici.data.download.HttpAudioDownloader
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * Gerçek HTTP indirme testleri: yerel bir HTTP sunucusu üzerinden akış indirme, ilerleme,
 * hata kodları ve `Range` ile kaldığı yerden devam etme.
 */
class HttpAudioDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: HttpServer
    private lateinit var payload: ByteArray

    private val downloader = HttpAudioDownloader(
        connectTimeoutMillis = 5_000,
        readTimeoutMillis = 5_000,
        chunkSize = 4 * 1024,
    )

    @Before
    fun setUp() {
        // ID3 etiketiyle başlayan 40 KB'lik sahte MP3 içeriği (gerçek bayt akışı).
        payload = ByteArray(40 * 1024)
        payload[0] = 'I'.code.toByte()
        payload[1] = 'D'.code.toByte()
        payload[2] = '3'.code.toByte()
        for (index in 3 until payload.size) payload[index] = (index % 251).toByte()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newSingleThreadExecutor()
        server.createContext("/parca.mp3") { exchange -> respondFile(exchange) }
        server.createContext("/kismi.mp3") { exchange -> respondFile(exchange) }
        server.createContext("/hata.mp3") { exchange -> exchange.respond(500, "sunucu hatası".toByteArray()) }
        server.createContext("/yok.mp3") { exchange -> exchange.respond(404, "bulunamadı".toByteArray()) }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun HttpExchange.respond(code: Int, body: ByteArray) {
        sendResponseHeaders(code, body.size.toLong())
        responseBody.use { it.write(body) }
    }

    private fun respondFile(exchange: HttpExchange) {
        val rangeHeader = exchange.requestHeaders.getFirst("Range")
        val startAt = rangeHeader
            ?.substringAfter("bytes=", "")
            ?.substringBefore('-')
            ?.toLongOrNull()
            ?: 0L

        if (startAt in 1 until payload.size) {
            val remaining = payload.copyOfRange(startAt.toInt(), payload.size)
            exchange.responseHeaders.add("Content-Type", "audio/mpeg")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.responseHeaders.add(
                "Content-Range",
                "bytes ${startAt}-${payload.size - 1}/${payload.size}",
            )
            exchange.sendResponseHeaders(206, remaining.size.toLong())
            exchange.responseBody.use { it.write(remaining) }
        } else {
            exchange.responseHeaders.add("Content-Type", "audio/mpeg")
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
    }

    private fun urlFor(path: String) = "http://127.0.0.1:${server.address.port}$path"

    @Test
    fun `dosya akis halinde indirilir ve ilerleme gercek baytlardan gelir`() = runTest {
        val target = File(tempFolder.newFolder("indirme"), "parca.mp3")
        val progressValues = mutableListOf<DownloadProgress>()

        val result = downloader.download(urlFor("/parca.mp3"), target) { progress ->
            progressValues += progress
        }

        assertEquals(payload.size.toLong(), result.totalBytes)
        assertEquals(payload.size.toLong(), target.length())
        assertTrue(target.readBytes().contentEquals(payload))
        assertEquals("audio/mpeg", result.contentType)
        // İlerleme birden fazla adımda ve artan biçimde bildirilir, son değer %100'dür.
        assertTrue(progressValues.size >= 3)
        assertEquals(100, progressValues.last().percent)
        assertEquals(payload.size.toLong(), progressValues.last().downloadedBytes)
    }

    @Test
    fun `5xx hatasi yeniden denenebilir`() = runTest {
        val target = File(tempFolder.newFolder("hata"), "hata.mp3")

        val error = runCatching { downloader.download(urlFor("/hata.mp3"), target) {} }
            .exceptionOrNull()

        assertTrue(error is AudioDownloadException)
        assertTrue((error as AudioDownloadException).retryable)
    }

    @Test
    fun `4xx hatasi kalicidir`() = runTest {
        val target = File(tempFolder.newFolder("yok"), "yok.mp3")

        val error = runCatching { downloader.download(urlFor("/yok.mp3"), target) {} }
            .exceptionOrNull()

        assertTrue(error is AudioDownloadException)
        assertTrue(!(error as AudioDownloadException).retryable)
    }

    @Test
    fun `yarim kalan indirme range ile surdurulur`() = runTest {
        val directory = tempFolder.newFolder("devam")
        val target = File(directory, "kismi.mp3")
        val half = payload.size / 2
        target.writeBytes(payload.copyOfRange(0, half))

        val result = downloader.download(urlFor("/kismi.mp3"), target) {}

        assertTrue(result.resumed)
        assertEquals(payload.size.toLong(), target.length())
        assertTrue(target.readBytes().contentEquals(payload))
    }
}
