package com.ozzkkk.mp3topluindirici.data.convert

import android.media.MediaMetadataRetriever
import java.io.File

/** Kaynak dosyadan okunan ses etiketleri (MP3'e yazılacak alanlar). */
data class AudioMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: String? = null,
) {
    val isEmpty: Boolean
        get() = title.isNullOrBlank() && artist.isNullOrBlank() &&
            album.isNullOrBlank() && year.isNullOrBlank()

    /** Boş alanları [fallbackTitle] ile tamamlar. */
    fun withFallbackTitle(fallbackTitle: String): AudioMetadata =
        if (title.isNullOrBlank()) copy(title = fallbackTitle) else this
}

/** Kaynak dosyanın etiketlerini okuyan bileşen (test edilebilirlik için arayüz). */
interface AudioMetadataReader {
    fun read(source: File): AudioMetadata
}

/** Etiket okumayan uygulama (testler ve etiketsiz kaynaklar için). */
object NoAudioMetadataReader : AudioMetadataReader {
    override fun read(source: File): AudioMetadata = AudioMetadata()
}

/** Android'in yerleşik `MediaMetadataRetriever` bileşeni ile etiket okur. */
class MediaMetadataAudioReader : AudioMetadataReader {

    override fun read(source: File): AudioMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(source.absolutePath)
            AudioMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                        ?.take(4),
            )
        } catch (error: Exception) {
            // Etiket okunamaması dönüştürmeyi engellemez.
            AudioMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }
}
