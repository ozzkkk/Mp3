package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistFetchError
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistResult
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubeApiException
import com.ozzkkk.mp3topluindirici.data.remote.youtube.HttpYouTubeApiService
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YOUTUBE_API_KEY_HEADER
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubeApiService
import com.ozzkkk.mp3topluindirici.data.remote.youtube.YouTubeDataApiRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class YouTubeDataApiRepositoryTest {

    private val playlistUrl = "https://www.youtube.com/playlist?list=PL_TEST_123"

    private val playlistJson = """
        {"items":[{"snippet":{"title":"Test Listesi","channelTitle":"Kanalım",
        "thumbnails":{"medium":{"url":"https://i.ytimg.com/pl.jpg"}}}}]}
    """.trimIndent()

    private val page1Json = """
        {"items":[{"snippet":{"title":"Parça 1","channelTitle":"Sanatçı A",
        "thumbnails":{"high":{"url":"https://i.ytimg.com/1.jpg"}}},
        "contentDetails":{"videoId":"vid1"}}],"nextPageToken":"PAGE2"}
    """.trimIndent()

    private val page2Json = """
        {"items":[{"snippet":{"title":"Parça 2","channelTitle":"Sanatçı B",
        "thumbnails":{"default":{"url":"https://i.ytimg.com/2.jpg"}}},
        "contentDetails":{"videoId":"vid2"}}]}
    """.trimIndent()

    private val videosJson = """
        {"items":[{"id":"vid1","contentDetails":{"duration":"PT3M45S"}},
        {"id":"vid2","contentDetails":{"duration":"PT1H2M3S"}}]}
    """.trimIndent()

    private fun fakeService(handler: (String, Map<String, String>) -> String) =
        object : YouTubeApiService {
            val calls = mutableListOf<Pair<String, Map<String, String>>>()
            val headerCalls = mutableListOf<Map<String, String>>()
            override suspend fun get(
                endpoint: String,
                query: Map<String, String>,
                headers: Map<String, String>,
            ): String {
                calls += endpoint to query
                headerCalls += headers
                return handler(endpoint, query)
            }
        }

    @Test
    fun `anahtar yoksa ag istegi yapilmaz`() = runTest {
        val service = fakeService { _, _ -> playlistJson }
        val repository = YouTubeDataApiRepository(service, { "" })

        val result = repository.fetchPlaylist(playlistUrl)

        assertTrue(result is PlaylistResult.Error)
        assertEquals(PlaylistFetchError.API_KEY_MISSING, (result as PlaylistResult.Error).error)
        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun `gecersiz url reddedilir`() = runTest {
        val service = fakeService { _, _ -> playlistJson }
        val repository = YouTubeDataApiRepository(service, { "test-key" })

        val result = repository.fetchPlaylist("https://example.com/playlist?list=PL_TEST_123")

        assertEquals(
            PlaylistFetchError.INVALID_URL,
            (result as PlaylistResult.Error).error,
        )
        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun `sayfalari ve sureleri okuyarak parca listesi olusturur`() = runTest {
        val service = fakeService { endpoint, query ->
            when (endpoint) {
                "playlists" -> playlistJson
                "playlistItems" -> if (query["pageToken"] == "PAGE2") page2Json else page1Json
                "videos" -> videosJson
                else -> error("Beklenmeyen uç nokta: $endpoint")
            }
        }
        val repository = YouTubeDataApiRepository(service, { "test-key" })

        val result = repository.fetchPlaylist(playlistUrl)

        assertTrue(result is PlaylistResult.Success)
        val playlist = (result as PlaylistResult.Success).playlist
        assertEquals("PL_TEST_123", playlist.id)
        assertEquals("Test Listesi", playlist.title)
        assertEquals("Kanalım", playlist.channelTitle)
        assertEquals("https://i.ytimg.com/pl.jpg", playlist.thumbnailUrl)
        assertEquals(2, playlist.tracks.size)
        assertEquals("Parça 1", playlist.tracks[0].title)
        assertEquals("Sanatçı A", playlist.tracks[0].channelTitle)
        assertEquals(225_000L, playlist.tracks[0].durationMillis)
        assertEquals("https://i.ytimg.com/1.jpg", playlist.tracks[0].thumbnailUrl)
        assertEquals("vid2", playlist.tracks[1].videoId)
        assertEquals(3_723_000L, playlist.tracks[1].durationMillis)
        // API anahtarı URL sorgusunda değil, X-Goog-Api-Key başlığında taşınır.
        assertTrue(service.calls.none { it.second.containsKey("key") })
        assertTrue(service.calls.all { it.second.values.none { value -> value == "test-key" } })
        assertEquals("test-key", service.headerCalls.first()[YOUTUBE_API_KEY_HEADER])
        assertEquals(4, service.calls.size)
    }

    @Test
    fun `api ve ag hatalari kullaniciya bildirilir`() = runTest {
        val apiErrorService = fakeService { _, _ -> throw YouTubeApiException(403, "quotaExceeded") }
        val apiError = YouTubeDataApiRepository(apiErrorService, { "test-key" })
            .fetchPlaylist(playlistUrl)
        assertEquals(
            PlaylistFetchError.API_ERROR,
            (apiError as PlaylistResult.Error).error,
        )

        val networkService = fakeService { _, _ -> throw IOException("zaman aşımı") }
        val networkError = YouTubeDataApiRepository(networkService, { "test-key" })
            .fetchPlaylist(playlistUrl)
        assertEquals(
            PlaylistFetchError.NETWORK,
            (networkError as PlaylistResult.Error).error,
        )
    }

    @Test
    fun `bos liste uygun hata ile sonuclanir`() = runTest {
        val service = fakeService { _, _ -> """{"items":[]}""" }
        val result = YouTubeDataApiRepository(service, { "test-key" })
            .fetchPlaylist(playlistUrl)

        assertEquals(
            PlaylistFetchError.EMPTY_PLAYLIST,
            (result as PlaylistResult.Error).error,
        )
    }

    @Test
    fun `hata govdesinde gecen anahtar maskelenir`() {
        val redacted = HttpYouTubeApiService().redact(
            "Hata: GIZLI_ANAHTAR_123 gecersiz",
            mapOf(YOUTUBE_API_KEY_HEADER to "GIZLI_ANAHTAR_123"),
        )

        assertFalse(redacted.contains("GIZLI_ANAHTAR_123"))
        assertTrue(redacted.contains("***"))
    }
}
