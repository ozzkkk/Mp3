package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.download.MediaAudioRow
import com.ozzkkk.mp3topluindirici.data.download.toDownloadedAudio
import com.ozzkkk.mp3topluindirici.ui.feature.formatFileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * İndirilenler listesi testleri: MediaStore satırlarının modele çevrilmesi ve boyut biçimlendirmesi.
 * Liste yalnızca gerçek kitaplık kayıtlarından üretilir; boş sonuç boş liste döner.
 */
class DownloadsListingTest {

    private val base = "content://media/external/audio/media"

    private fun row(
        id: Long = 1L,
        name: String? = "parca.mp3",
        mime: String? = "audio/mpeg",
        size: Long = 4_400_000L,
        dateAdded: Long = 1_700_000_000L,
    ) = MediaAudioRow(
        id = id,
        displayName = name,
        mimeType = mime,
        sizeBytes = size,
        relativePath = "Music/Mp3 Toplu Indirici",
        dataPath = "/storage/emulated/0/Music/Mp3 Toplu Indirici/$name",
        dateAddedSeconds = dateAdded,
    )

    @Test
    fun `media store satiri indirilen modele cevrilir`() {
        val result = listOf(row()).toDownloadedAudio(base)

        assertEquals(1, result.size)
        val item = result.single()
        assertEquals("1", item.id)
        assertEquals("parca.mp3", item.displayName)
        assertEquals("MP3", item.formatLabel)
        assertEquals("audio/mpeg", item.mimeType)
        assertEquals(4_400_000L, item.sizeBytes)
        assertEquals("$base/1", item.contentUri)
        assertEquals("Music/Mp3 Toplu Indirici", item.folderPath)
        assertEquals(1_700_000_000_000L, item.addedAtMillis)
    }

    @Test
    fun `bicimi taninmayan ve adsiz kayitlar listelenmez`() {
        val rows = listOf(
            row(id = 1, name = "notlar.txt", mime = "text/plain"),
            row(id = 2, name = "   ", mime = "audio/mpeg"),
            row(id = 3, name = "sarki.ogg", mime = "application/ogg"),
        )

        val result = rows.toDownloadedAudio(base)

        assertEquals(1, result.size)
        assertEquals("sarki.ogg", result.single().displayName)
        assertEquals("OGG", result.single().formatLabel)
    }

    @Test
    fun `liste en yeni dosyadan eskiye siralanir`() {
        val rows = listOf(
            row(id = 1, name = "eski.mp3", dateAdded = 1_600_000_000L),
            row(id = 2, name = "yeni.mp3", dateAdded = 1_700_000_000L),
        )

        val result = rows.toDownloadedAudio(base)

        assertEquals(listOf("yeni.mp3", "eski.mp3"), result.map { it.displayName })
    }

    @Test
    fun `bos kitaplik bos liste doner`() {
        assertTrue(emptyList<MediaAudioRow>().toDownloadedAudio(base).isEmpty())
    }

    @Test
    fun `dosya boyutu okunabilir bicimde gosterilir`() {
        assertEquals("—", formatFileSize(0L))
        assertEquals("512 B", formatFileSize(512L))
        assertEquals("2 KB", formatFileSize(2_048L))
        assertEquals("3,4 MB", formatFileSize(3_600_000L))
        assertEquals("1,5 GB", formatFileSize(1_610_612_736L))
    }
}
