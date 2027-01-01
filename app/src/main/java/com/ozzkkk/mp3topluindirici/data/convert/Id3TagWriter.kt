package com.ozzkkk.mp3topluindirici.data.convert

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * ID3v2.3 etiket yazıcı (bağımlılık yok, JVM'de test edilebilir).
 *
 * Metin çerçeveleri Türkçe karakterleri kaybetmemek için UTF-16 (BOM'lu) kodlanır.
 * Etiket dosyanın **başına** yazılır; böylece kodlama tek geçişte akış olarak yapılabilir.
 */
object Id3TagWriter {

    private const val HEADER_SIZE = 10
    private const val ENCODING_UTF16_BOM: Byte = 0x01

    /** Çerçeve kimlikleri: başlık, sanatçı, albüm, yıl. */
    private const val FRAME_TITLE = "TIT2"
    private const val FRAME_ARTIST = "TPE1"
    private const val FRAME_ALBUM = "TALB"
    private const val FRAME_YEAR = "TYER"

    /** Bellekte oluşturulan etiket baytları (testler ve küçük yazımlar için). */
    fun build(metadata: AudioMetadata): ByteArray {
        val frames = ByteArrayOutputStream()
        appendTextFrame(frames, FRAME_TITLE, metadata.title)
        appendTextFrame(frames, FRAME_ARTIST, metadata.artist)
        appendTextFrame(frames, FRAME_ALBUM, metadata.album)
        appendTextFrame(frames, FRAME_YEAR, metadata.year?.take(4))

        val framesBytes = frames.toByteArray()
        val out = ByteArrayOutputStream(HEADER_SIZE + framesBytes.size)
        out.write('I'.code)
        out.write('D'.code)
        out.write('3'.code)
        out.write(0x03) // sürüm 2.3
        out.write(0x00) // revizyon
        out.write(0x00) // bayrak yok
        out.write(syncSafeSize(framesBytes.size))
        out.write(framesBytes)
        return out.toByteArray()
    }

    /** Etiketi doğrudan akışa yazar; etiket boşsa hiçbir şey yazmaz. */
    fun write(output: OutputStream, metadata: AudioMetadata) {
        if (metadata.isEmpty) return
        output.write(build(metadata))
    }

    private fun appendTextFrame(target: ByteArrayOutputStream, frameId: String, value: String?) {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return

        // UTF-16LE + BOM (0xFF 0xFE) → çerçeve gövdesi: kodlama baytı + metin
        val textBytes = text.toByteArray(Charsets.UTF_16LE)
        val body = ByteArray(3 + textBytes.size)
        body[0] = ENCODING_UTF16_BOM
        body[1] = 0xFF.toByte()
        body[2] = 0xFE.toByte()
        textBytes.copyInto(body, 3)

        target.write(frameId.toByteArray(Charsets.US_ASCII))
        target.write(int32BigEndian(body.size))
        target.write(0x00) // bayrak
        target.write(0x00)
        target.write(body)
    }

    private fun int32BigEndian(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun syncSafeSize(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )
}
