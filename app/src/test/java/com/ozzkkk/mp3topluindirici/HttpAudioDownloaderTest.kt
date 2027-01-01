package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.AudioDownloadException
import com.ozzkkk.mp3topluindirici.data.download.DownloadProgress
import com.ozzkkk.mp3topluindirici.data.download.HttpAudioDownloader
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gerçek HTTP indirme testleri: yerel bir soket sunucusu üzerinden akış indirme, ilerleme,
 * hata kodları ve `Range` ile kaldığı yerden devam etme.
 *
 * Android birim test sınıf yolunda `com.sun.net.httpserver` bulunmadığı için test sunucusu
 * `java.net.ServerSocket` ile kurulur (ek bağımlılık gerekmez).
 */
class HttpAudioDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: TestHttpServer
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
        server = TestHttpServer(payload)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun urlFor(path: String) = "http://127.0.0.1:${server.port}$path"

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

    /** Minimal HTTP/1.1 sunucusu: 200, 206 (Range), 404 ve 500 yanıtları üretir. */
    private class TestHttpServer(private val payload: ByteArray) : AutoCloseable {

        private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        private val worker = Thread {
            while (running.get()) {
                try {
                    socket.accept().use { client -> handle(client) }
                } catch (error: Exception) {
                    if (running.get()) continue else break
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        val port: Int get() = socket.localPort

        private fun handle(client: Socket) {
            val reader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val requestLine = reader.readLine() ?: return
            val path = requestLine.split(' ').getOrNull(1).orEmpty()

            var rangeStart = 0L
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeStart = line.substringAfter("bytes=", "")
                        .substringBefore('-')
                        .toLongOrNull() ?: 0L
                }
            }

            val output = client.getOutputStream()
            when {
                path.startsWith("/hata") -> output.writeResponse(
                    code = 500,
                    reason = "Internal Server Error",
                    contentType = "text/plain",
                    body = "sunucu hatası".toByteArray(),
                )
                path.startsWith("/yok") -> output.writeResponse(
                    code = 404,
                    reason = "Not Found",
                    contentType = "text/plain",
                    body = "bulunamadı".toByteArray(),
                )
                rangeStart in 1 until payload.size -> {
                    val remaining = payload.copyOfRange(rangeStart.toInt(), payload.size)
                    output.writeResponse(
                        code = 206,
                        reason = "Partial Content",
                        contentType = "audio/mpeg",
                        body = remaining,
                        extraHeaders = mapOf(
                            "Content-Range" to "bytes $rangeStart-${payload.size - 1}/${payload.size}",
                        ),
                    )
                }
                else -> output.writeResponse(
                    code = 200,
                    reason = "OK",
                    contentType = "audio/mpeg",
                    body = payload,
                )
            }
            output.flush()
        }

        private fun java.io.OutputStream.writeResponse(
            code: Int,
            reason: String,
            contentType: String,
            body: ByteArray,
            extraHeaders: Map<String, String> = emptyMap(),
        ) {
            val headers = buildString {
                append("HTTP/1.1 $code $reason\r\n")
                append("Content-Type: $contentType\r\n")
                append("Content-Length: ${body.size}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Connection: close\r\n")
                extraHeaders.forEach { (name, value) -> append("$name: $value\r\n") }
                append("\r\n")
            }
            write(headers.toByteArray(Charsets.ISO_8859_1))
            write(body)
        }

        override fun close() {
            running.set(false)
            runCatching { socket.close() }
            worker.join(1_000)
        }
    }
}
