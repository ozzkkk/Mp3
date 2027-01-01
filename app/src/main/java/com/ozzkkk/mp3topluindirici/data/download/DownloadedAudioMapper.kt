package com.ozzkkk.mp3topluindirici.data.download

import com.ozzkkk.mp3topluindirici.domain.model.AudioFileFormat
import com.ozzkkk.mp3topluindirici.domain.model.DownloadedAudio

/**
 * MediaStore'dan okunan ham ses satırı.
 * Sorgu katmanından bağımsız, saf veri olarak tutulur; böylece eşleme mantığı JVM'de test edilebilir.
 */
data class MediaAudioRow(
    val id: Long,
    val displayName: String?,
    val mimeType: String?,
    val sizeBytes: Long,
    val relativePath: String?,
    val dataPath: String?,
    val dateAddedSeconds: Long,
)

/**
 * Ham MediaStore satırlarını indirilenler listesine çevirir.
 *
 * - Yalnızca biçimi **tanınan** ses dosyaları listelenir (gerçek kitaplık verisi).
 * - Adı boş kayıtlar atlanır.
 * - Sıralama en yeni dosyadan eskiye doğrudur.
 */
fun List<MediaAudioRow>.toDownloadedAudio(contentUriBase: String): List<DownloadedAudio> = this
    .mapNotNull { row ->
        val name = row.displayName?.trim().orEmpty()
        if (name.isEmpty()) return@mapNotNull null
        val format = AudioFileFormat.fromContentType(row.mimeType)
            ?: AudioFileFormat.fromUrl(name)
            ?: return@mapNotNull null
        DownloadedAudio(
            id = row.id.toString(),
            displayName = name,
            sizeBytes = row.sizeBytes,
            contentUri = "$contentUriBase/${row.id}",
            mimeType = row.mimeType ?: format.mimeType,
            formatLabel = format.label,
            folderPath = row.relativePath ?: row.dataPath,
            addedAtMillis = row.dateAddedSeconds * 1000L,
        )
    }
    .sortedByDescending { it.addedAtMillis }
