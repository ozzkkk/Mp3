package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbeException
import com.ozzkkk.mp3topluindirici.data.download.HttpAudioLinkProbe
import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bağlantı bilgisi sorgusu testleri: sunucudan okunan gerçek dosya adı, içerik türü ve boyut.
 *
 * Android birim test sınıf yolunda `com.sun.net.httpserver` bulunmadığı için test sunucusu
 * `java.net.ServerSocket` ile kurulur.
 */
class AudioLinkProbeTest {

    private lateinit var server: ProbeTestServer
    private val probe = HttpAudioLinkProbe(
        connectTimeoutMillis = 5_000,
        readTimeoutMillis = 5_000,
    )

    @Before
    fun setUp() {
        server = ProbeTestServer()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun urlFor(path: String) = "http://127.0.0.1:${server.port}$path"

    @Test
    fun `head istegiyle dosya adi tur ve boyut okunur`() = runTest {
        val result = probe.probe(urlFor("/parca.mp3"))

        assertEquals(123_456L, result.sizeBytes)
        assertEquals("audio/mpeg", result.contentType)
        assertEquals("parca.mp3", result.fileName)
        assertEquals(AudioFileFormat.MP3, result.format)
        assertTrue(result.acceptsRanges)
    }

    @Test
    fun `head desteklenmiyorsa aralik istegiyle toplam boyut okunur`() = runTest {
        val result = probe.probe(urlFor("/head-yok.mp3"))

        // Sunucu 405 döndürdüğü için `Range: bytes=0-0` isteğine geçilir; toplam boyut
        // Content-Range başlığından okunur, tek baytlık Content-Length toplam sanılmaz.
        assertEquals(987_654L, result.sizeBytes)
        assertEquals(AudioFileFormat.MP3, result.format)
        assertTrue(result.acceptsRanges)
    }

    @Test
    fun `sunucu boyut bildirmiyorsa boyut null kalir`() = runTest {
        val result = probe.probe(urlFor("/boyut-yok.mp3"))

        // Boyut uydurulmaz: sunucu Content-Length göndermediyse alan null kalır.
        assertNull(result.sizeBytes)
        assertEquals(AudioFileFormat.MP3, result.format)
    }

    @Test
    fun `404 hatasi kalicidir`() = runTest {
        val error = runCatching { probe.probe(urlFor("/yok.mp3")) }.exceptionOrNull()

        assertTrue(error is AudioLinkProbeException)
        assertFalse((error as AudioLinkProbeException).retryable)
    }

    @Test
    fun `500 hatasi yeniden denenebilir`() = runTest {
        val error = runCatching { probe.probe(urlFor("/hata.mp3")) }.exceptionOrNull()

        assertTrue(error is AudioLinkProbeException)
        assertTrue((error as AudioLinkProbeException).retryable)
    }

    @Test
    fun `content range toplam boyutu ayristirilir`() {
        assertEquals(12_345L, HttpAudioLinkProbe.parseContentRangeTotal("bytes 0-0/12345"))
        assertEquals(9_999_999L, HttpAudioLinkProbe.parseContentRangeTotal("bytes 100-200/9999999"))
        assertNull(HttpAudioLinkProbe.parseContentRangeTotal("bytes 0-0/*"))
        assertNull(HttpAudioLinkProbe.parseContentRangeTotal(null))
    }

    @Test
    fun `content disposition dosya adi ayristirilir`() {
        assertEquals(
            "parca.mp3",
            HttpAudioLinkProbe.parseFileName("attachment; filename=\"parca.mp3\""),
        )
        assertEquals(
            "sarki.mp3",
            HttpAudioLinkProbe.parseFileName("attachment; filename=sarki.mp3"),
        )
        assertEquals(
            "çiçek.mp3",
            HttpAudioLinkProbe.parseFileName("attachment; filename*=UTF-8''%C3%A7i%C3%A7ek.mp3"),
        )
        assertNull(HttpAudioLinkProbe.parseFileName(null))
    }

    /** Minimal HTTP/1.1 sunucusu: HEAD, 405 + aralık isteği, boyutsuz 200, 404 ve 500 yanıtları. */
    private class ProbeTestServer : AutoCloseable {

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
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val path = parts.getOrNull(1).orEmpty()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }

            val output = client.getOutputStream()
            when {
                path.startsWith("/yok") -> output.writeHead(
                    code = 404,
                    reason = "Not Found",
                    contentType = "text/plain",
                    contentLength = 0L,
                )
                path.startsWith("/hata") -> output.writeHead(
                    code = 500,
                    reason = "Internal Server Error",
                    contentType = "text/plain",
                    contentLength = 0L,
                )
                path.startsWith("/head-yok") && method == "HEAD" -> output.writeHead(
                    code = 405,
                    reason = "Method Not Allowed",
                    contentType = "text/plain",
                    contentLength = 0L,
                )
                path.startsWith("/head-yok") -> {
                    output.writeHead(
                        code = 206,
                        reason = "Partial Content",
                        contentType = "audio/mpeg",
                        contentLength = 1L,
                        extraHeaders = mapOf(
                            "Content-Range" to "bytes 0-0/987654",
                            "Accept-Ranges" to "bytes",
                        ),
                    )
                    output.write(byteArrayOf(0x49))
                }
                // Content-Length göndermeyen (boyut bildirmeyen) yanıt.
                path.startsWith("/boyut-yok") -> {
                    val headers = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: audio/mpeg\r\n")
                        append("Connection: close\r\n")
                        append("\r\n")
                    }
                    output.write(headers.toByteArray(Charsets.ISO_8859_1))
                }
                else -> output.writeHead(
                    code = 200,
                    reason = "OK",
                    contentType = "audio/mpeg",
                    contentLength = 123_456L,
                    extraHeaders = mapOf(
                        "Accept-Ranges" to "bytes",
                        "Content-Disposition" to "attachment; filename=\"parca.mp3\"",
                    ),
                )
            }
            output.flush()
        }

        private fun java.io.OutputStream.writeHead(
            code: Int,
            reason: String,
            contentType: String,
            contentLength: Long,
            extraHeaders: Map<String, String> = emptyMap(),
        ) {
            val headers = buildString {
                append("HTTP/1.1 $code $reason\r\n")
                append("Content-Type: $contentType\r\n")
                append("Content-Length: $contentLength\r\n")
                append("Connection: close\r\n")
                extraHeaders.forEach { (name, value) -> append("$name: $value\r\n") }
                append("\r\n")
            }
            write(headers.toByteArray(Charsets.ISO_8859_1))
        }

        override fun close() {
            running.set(false)
            runCatching { socket.close() }
            worker.join(1_000)
        }
    }
}
