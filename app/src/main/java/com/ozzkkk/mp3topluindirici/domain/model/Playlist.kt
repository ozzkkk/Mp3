package com.ozzkkk.mp3topluindirici.domain.model

/** YouTube Data API v3 üzerinden okunan oynatma listesi parçası. */
data class PlaylistTrack(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val durationMillis: Long,
    val thumbnailUrl: String,
)

/** Oynatma listesi üst bilgisi ve parçaları. */
data class PlaylistDetails(
    val id: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String?,
    val tracks: List<PlaylistTrack>,
)
