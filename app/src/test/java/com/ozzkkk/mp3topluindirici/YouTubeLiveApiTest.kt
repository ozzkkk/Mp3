package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.remote.youtube.HttpYouTubeApiService
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistResult
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubeDataApiRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Gerçek YouTube Data API bağlantısını uçtan uca doğrular: bağlantı → oynatma listesi →
 * parça adı/kanal/süre/kapak görseli. Uygulamanın kullandığı gerçek HTTP katmanını çalıştırır.
 *
 * Yalnızca `YOUTUBE_API_KEY` ortam değişkeni tanımlıysa çalışır (CI'da `secrets.YOUTUBE_API_KEY`
 * ile beslenir); anahtar yoksa test atlanır. Anahtar hiçbir hata mesajına veya loga yazılmaz.
 */
class YouTubeLiveApiTest {

    private val apiKey: String = System.getenv("YOUTUBE_API_KEY").orEmpty()

    /** Herkese açık bir kanalın yüklenen videolar oynatma listesi (`UU...`). */
    private val publicPlaylistUrl =
        "https://www.youtube.com/playlist?list=UUJtUOos_MwJa_Ewii-R3cJA"

    @Test
    fun `gercek oynatma listesi bagi parca listesi dondurur`() = runBlocking {
        assumeTrue(
            "YOUTUBE_API_KEY tanımlı değil; canlı bağlantı testi atlandı.",
            apiKey.isNotBlank(),
        )

        val repository = YouTubeDataApiRepository(
            apiService = HttpYouTubeApiService(),
            apiKeyProvider = { apiKey },
        )

        val result = repository.fetchPlaylist(publicPlaylistUrl)
        val errorDetail = (result as? PlaylistResult.Error)?.detail
        assertTrue(
            "Hata ayrıntısı API anahtarını içermemeli.",
            errorDetail == null || !errorDetail.contains(apiKey),
        )

        assertTrue("Beklenen sonuç Success, gelen: $result", result is PlaylistResult.Success)
        val playlist = (result as PlaylistResult.Success).playlist

        assertTrue("Oynatma listesi başlığı boş olmamalı.", playlist.title.isNotBlank())
        assertTrue("Parça listesi boş olmamalı.", playlist.tracks.isNotEmpty())
        assertTrue(
            "Her parçanın adı ve kanal adı dolu olmalı.",
            playlist.tracks.all { it.title.isNotBlank() && it.channelTitle.isNotBlank() },
        )
        assertTrue(
            "En az bir parçanın süresi okunmalı.",
            playlist.tracks.any { it.durationMillis > 0L },
        )
        assertTrue(
            "Her parçanın kapak görseli adresi dolu olmalı.",
            playlist.tracks.all { it.thumbnailUrl.startsWith("https://") },
        )
    }
}
