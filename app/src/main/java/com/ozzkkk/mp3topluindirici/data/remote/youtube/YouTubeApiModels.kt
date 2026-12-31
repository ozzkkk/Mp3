package com.ozzkkk.mp3topluindirici.data.remote.youtube

import com.google.gson.annotations.SerializedName

/** YouTube Data API v3 yanıt DTO'ları (yalnızca liste okuma; ses indirme içermez). */

data class ThumbnailDto(@SerializedName("url") val url: String? = null)

data class ThumbnailsDto(
    @SerializedName("default") val default: ThumbnailDto? = null,
    @SerializedName("medium") val medium: ThumbnailDto? = null,
    @SerializedName("high") val high: ThumbnailDto? = null,
    @SerializedName("standard") val standard: ThumbnailDto? = null,
    @SerializedName("maxres") val maxres: ThumbnailDto? = null,
) {
    fun bestUrl(): String? = maxres?.url
        ?: standard?.url
        ?: high?.url
        ?: medium?.url
        ?: default?.url
}

data class PlaylistSnippetDto(
    @SerializedName("title") val title: String? = null,
    @SerializedName("channelTitle") val channelTitle: String? = null,
    @SerializedName("thumbnails") val thumbnails: ThumbnailsDto? = null,
)

data class PlaylistItemContentDto(
    @SerializedName("videoId") val videoId: String? = null,
)

data class PlaylistItemDto(
    @SerializedName("snippet") val snippet: PlaylistSnippetDto? = null,
    @SerializedName("contentDetails") val contentDetails: PlaylistItemContentDto? = null,
)

data class PlaylistItemsResponse(
    @SerializedName("items") val items: List<PlaylistItemDto>? = null,
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
)

typealias PlaylistListResponse = PlaylistItemsResponse

data class VideoContentDetailsDto(
    @SerializedName("duration") val duration: String? = null,
)

data class VideoDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("contentDetails") val contentDetails: VideoContentDetailsDto? = null,
)

data class VideosResponse(
    @SerializedName("items") val items: List<VideoDto>? = null,
)
