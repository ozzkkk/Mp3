package com.ozzkkk.mp3topluindirici.domain.model

import java.net.URI

/**
 * Desteklenen ses dosyası biçimleri.
 * Biçim; URL uzantısından, sunucunun `Content-Type` başlığından veya indirilen ilk baytlardan
 * (magic bytes) tanınır. Böylece uzantısı yanlış olan dosyalar da doğru sınıflandırılır.
 */
enum class AudioFileFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
) {
    MP3("mp3", "audio/mpeg", "MP3"),
    M4A("m4a", "audio/mp4", "M4A"),
    WAV("wav", "audio/wav", "WAV"),
    OGG("ogg", "audio/ogg", "OGG"),
    ;

    companion object {

        /** URL yolundaki uzantıya göre biçim (sorgu parametreleri yok sayılır). */
        fun fromUrl(url: String?): AudioFileFormat? {
            if (url.isNullOrBlank()) return null
            val path = runCatching { URI(url.trim()).path }.getOrNull() ?: return null
            val extension = path.substringAfterLast('.', "").lowercase()
            if (extension.isEmpty()) return null
            return entries.firstOrNull { it.extension == extension }
        }

        /** Sunucunun `Content-Type` başlığına göre biçim. */
        fun fromContentType(contentType: String?): AudioFileFormat? =
            when (contentType?.substringBefore(';')?.trim()?.lowercase()) {
                "audio/mpeg", "audio/mp3", "audio/x-mpeg" -> MP3
                "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac" -> M4A
                "audio/wav", "audio/x-wav", "audio/wave" -> WAV
                "audio/ogg", "application/ogg", "audio/vorbis" -> OGG
                else -> null
            }

        /** İndirilen ilk baytlara göre biçim (gerçek içerik doğrulaması). */
        fun fromMagicBytes(bytes: ByteArray, count: Int = bytes.size): AudioFileFormat? {
            if (count < 4) return null
            fun byteAt(index: Int): Int = bytes[index].toInt() and 0xFF
            fun textAt(offset: Int, length: Int): String =
                String(bytes, offset, length, Charsets.US_ASCII)

            if (count >= 3 && textAt(0, 3) == "ID3") return MP3
            if (byteAt(0) == 0xFF && (byteAt(1) and 0xE0) == 0xE0) return MP3
            if (count >= 8 && textAt(4, 4) == "ftyp") return M4A
            if (count >= 12 && textAt(0, 4) == "RIFF" && textAt(8, 4) == "WAVE") return WAV
            if (textAt(0, 4) == "OggS") return OGG
            return null
        }

        /** URL uzantısından veya başlıktan biçim çözülemezse varsayılan olarak MP3 kabul edilir. */
        fun detect(url: String?, contentType: String?, bytes: ByteArray? = null, count: Int = 0): AudioFileFormat =
            bytes?.let { fromMagicBytes(it, count) }
                ?: fromContentType(contentType)
                ?: fromUrl(url)
                ?: MP3
    }
}
