package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourceKind
import com.ozzkkk.mp3topluindirici.domain.usecase.AudioSourcePermissionPolicy
import com.ozzkkk.mp3topluindirici.domain.usecase.DownloadPermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSourcePermissionPolicyTest {

    private val policy = AudioSourcePermissionPolicy()

    @Test
    fun `youtube kaynaklari her zaman indirme disi siniflandirilir`() {
        assertEquals(
            AudioSourceKind.YOUTUBE,
            policy.kindOf(QueueItemKind.PLAYLIST, "https://www.youtube.com/playlist?list=PL1"),
        )
        assertEquals(
            AudioSourceKind.YOUTUBE,
            policy.kindOf(QueueItemKind.PLAYLIST, "https://www.youtube.com/watch?v=abc123"),
        )
        assertEquals(
            AudioSourceKind.YOUTUBE,
            policy.kindOf(QueueItemKind.PLAYLIST, "https://youtu.be/abc123"),
        )
        assertFalse(policy.canDownload(AudioSourceKind.YOUTUBE, DownloadPermission.GRANTED))
    }

    @Test
    fun `izin verilmemis kaynak indirilemez`() {
        assertFalse(
            policy.canDownload(AudioSourceKind.PERMITTED_DIRECT, DownloadPermission.UNVERIFIED),
        )
        assertTrue(
            policy.canDownload(AudioSourceKind.PERMITTED_DIRECT, DownloadPermission.GRANTED),
        )
    }

    @Test
    fun `ikinci asamada youtube kuyruk isleri planlanmaz`() {
        val item = QueueItem(
            id = "1",
            title = "Parça",
            sourceUrl = "https://www.youtube.com/watch?v=vid1",
            videoId = "vid1",
            kind = QueueItemKind.PLAYLIST,
        )
        assertFalse(policy.canSchedule(item))
    }

    @Test
    fun `yerel dosya donusturme isi yerel kaynak olarak siniflandirilir`() {
        assertEquals(
            AudioSourceKind.LOCAL_FILE,
            policy.kindOf(QueueItemKind.LOCAL_CONVERSION, null),
        )
    }
}
