package com.ozzkkk.mp3topluindirici.data.remote.youtube

import com.google.gson.Gson
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistDetails
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistTrack
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlParser
import java.io.IOException

enum class PlaylistFetchError {
    API_KEY_MISSING,
    INVALID_URL,
    EMPTY_PLAYLIST,
    NETWORK,
    API_ERROR,
    MALFORMED_RESPONSE,
}

sealed interface PlaylistResult {
    data class Success(val playlist: PlaylistDetails) : PlaylistResult
    data class Error(val error: PlaylistFetchError, val detail: String? = null) : PlaylistResult
}

/** YouTube liste meta verilerini okuma sözleşmesi (ses indirmeyle ilgisi yoktur). */
interface YouTubePlaylistRepository {
    suspend fun fetchPlaylist(url: String): PlaylistResult
}

/**
 * YouTube Data API v3 ile oynatma listesi başlığı, parça adları, kanal adları,
 * süreler ve kapak görsellerini okur. Ses indirme yapmaz; API anahtarı dışarıdan verilir.
 */
class YouTubeDataApiRepository(
    private val apiService: YouTubeApiService,
    private val apiKeyProvider: () -> String,
    private val json: Gson = Gson(),
) : YouTubePlaylistRepository {

    override suspend fun fetchPlaylist(url: String): PlaylistResult {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            return PlaylistResult.Error(PlaylistFetchError.API_KEY_MISSING)
        }
        val playlistId = PlaylistUrlParser.extractPlaylistId(url)
            ?: return PlaylistResult.Error(PlaylistFetchError.INVALID_URL)

        return try {
            // Anahtar sorgu parametresi olarak değil başlık olarak gönderilir: URL'lerde/loglarda görünmez.
            val authHeaders = mapOf(YOUTUBE_API_KEY_HEADER to apiKey)

            val playlistJson = apiService.get(
                "playlists",
                mapOf("part" to "snippet", "id" to playlistId),
                authHeaders,
            )
            val playlist = json.fromJson(playlistJson, PlaylistItemsResponse::class.java)
                .items?.firstOrNull()
                ?: return PlaylistResult.Error(PlaylistFetchError.EMPTY_PLAYLIST)
            val playlistSnippet = playlist.snippet
                ?: return PlaylistResult.Error(PlaylistFetchError.MALFORMED_RESPONSE)

            val playlistItems = mutableListOf<PlaylistItemDto>()
            var pageToken: String? = null
            do {
                val pageQuery = mapOf(
                    "part" to "snippet,contentDetails",
                    "playlistId" to playlistId,
                    "maxResults" to "50",
                ) + if (pageToken.isNullOrBlank()) emptyMap() else mapOf("pageToken" to pageToken)
                val pageJson = apiService.get("playlistItems", pageQuery, authHeaders)
                val page = json.fromJson(pageJson, PlaylistItemsResponse::class.java)
                page.items?.let { playlistItems.addAll(it) }
                pageToken = page.nextPageToken
            } while (!pageToken.isNullOrBlank())

            val videoIds = playlistItems.mapNotNull { it.contentDetails?.videoId }.distinct()
            val durations = fetchDurations(videoIds, authHeaders)

            val tracks = playlistItems.mapNotNull { item ->
                val videoId = item.contentDetails?.videoId ?: return@mapNotNull null
                val snippet = item.snippet ?: return@mapNotNull null
                PlaylistTrack(
                    videoId = videoId,
                    title = snippet.title.orEmpty(),
                    channelTitle = snippet.channelTitle.orEmpty(),
                    durationMillis = durations[videoId] ?: 0L,
                    thumbnailUrl = snippet.thumbnails?.bestUrl().orEmpty(),
                )
            }

            PlaylistResult.Success(
                PlaylistDetails(
                    id = playlistId,
                    title = playlistSnippet.title.orEmpty(),
                    channelTitle = playlistSnippet.channelTitle.orEmpty(),
                    thumbnailUrl = playlistSnippet.thumbnails?.bestUrl(),
                    tracks = tracks,
                ),
            )
        } catch (error: YouTubeApiException) {
            PlaylistResult.Error(PlaylistFetchError.API_ERROR, error.message)
        } catch (error: IOException) {
            PlaylistResult.Error(PlaylistFetchError.NETWORK, error.message)
        } catch (error: Exception) {
            PlaylistResult.Error(PlaylistFetchError.MALFORMED_RESPONSE, error.message)
        }
    }

    private suspend fun fetchDurations(
        videoIds: List<String>,
        authHeaders: Map<String, String>,
    ): Map<String, Long> {
        if (videoIds.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, Long>()
        for (batch in videoIds.chunked(50)) {
            val jsonResponse = apiService.get(
                "videos",
                mapOf("part" to "contentDetails", "id" to batch.joinToString(",")),
                authHeaders,
            )
            val videos = json.fromJson(jsonResponse, VideosResponse::class.java)
            videos.items?.forEach { video ->
                val id = video.id ?: return@forEach
                result[id] = YouTubeDurationParser.parseToMillis(video.contentDetails?.duration)
            }
        }
        return result
    }
}
