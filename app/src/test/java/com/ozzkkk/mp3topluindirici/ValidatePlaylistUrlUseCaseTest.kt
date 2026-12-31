package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlValidation
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidatePlaylistUrlUseCaseTest {

    private val useCase = ValidatePlaylistUrlUseCase()

    @Test
    fun `geçerli youtube liste bağlantısı kabul edilir`() {
        val url = "https://www.youtube.com/playlist?list=PL1234567890abcdef"
        val result = useCase(url)
        assertTrue(result is PlaylistUrlValidation.Valid)
        assertEquals(url, (result as PlaylistUrlValidation.Valid).link.url)
    }

    @Test
    fun `video bağlantısındaki liste kimliği kabul edilir ve boşluklar kırpılır`() {
        val url = "https://music.youtube.com/watch?v=abc123&list=PLxyz"
        val result = useCase("  $url  ")
        assertTrue(result is PlaylistUrlValidation.Valid)
        assertEquals(url, (result as PlaylistUrlValidation.Valid).link.url)
    }

    @Test
    fun `boş bağlantı reddedilir`() {
        assertEquals(
            PlaylistUrlError.EMPTY,
            errorOf(useCase("   ")),
        )
    }

    @Test
    fun `http ve https dışındaki şemalar reddedilir`() {
        assertEquals(
            PlaylistUrlError.INVALID_SCHEME,
            errorOf(useCase("ftp://youtube.com/playlist?list=PL123")),
        )
        assertEquals(
            PlaylistUrlError.INVALID_SCHEME,
            errorOf(useCase("youtube.com/playlist?list=PL123")),
        )
    }

    @Test
    fun `youtube dışındaki alan adları reddedilir`() {
        assertEquals(
            PlaylistUrlError.UNSUPPORTED_HOST,
            errorOf(useCase("https://example.com/playlist?list=PL123")),
        )
    }

    @Test
    fun `liste kimliği olmayan bağlantı reddedilir`() {
        assertEquals(
            PlaylistUrlError.MISSING_PLAYLIST_ID,
            errorOf(useCase("https://www.youtube.com/watch?v=abc123")),
        )
        assertEquals(
            PlaylistUrlError.MISSING_PLAYLIST_ID,
            errorOf(useCase("https://www.youtube.com/playlist?list=")),
        )
    }

    private fun errorOf(result: PlaylistUrlValidation): PlaylistUrlError =
        (result as PlaylistUrlValidation.Invalid).error
}
