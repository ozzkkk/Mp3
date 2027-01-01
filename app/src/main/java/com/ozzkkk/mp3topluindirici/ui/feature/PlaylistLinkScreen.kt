package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ozzkkk.mp3topluindirici.R
import com.ozzkkk.mp3topluindirici.data.remote.youtube.PlaylistFetchError
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistLink
import com.ozzkkk.mp3topluindirici.domain.usecase.DirectAudioUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
import com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase
import com.ozzkkk.mp3topluindirici.ui.theme.Mp3Theme

@Composable
fun PlaylistLinkScreen(
    viewModel: PlaylistLinkViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.infoMessage) {
        val message = state.infoMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.onInfoMessageShown()
        }
    }
    LaunchedEffect(state.fetchError) {
        val error = state.fetchError
        if (error != null) {
            snackbarHostState.showSnackbar(fetchErrorMessage(error))
            viewModel.onFetchErrorShown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        SectionScaffold(
            title = "YouTube liste bağlantısı ekle",
            onBack = onBack,
        ) { innerPadding ->
            Column(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            text = "Liste bağlantısını yapıştırın",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "YouTube Data API ile parça adı, kanal, süre ve kapak görselleri okunur; ses indirilmez.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = state.url,
                            onValueChange = viewModel::onUrlChanged,
                            label = { Text("YouTube liste URL'si") },
                            placeholder = { Text("https://www.youtube.com/playlist?list=...") },
                            singleLine = true,
                            isError = state.error != null,
                            supportingText = {
                                val error = state.error
                                if (error != null) {
                                    Text(errorMessage(error))
                                } else {
                                    Text("https://youtube.com/playlist?list=... biçiminde olmalıdır")
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = viewModel::onFetchPlaylistClicked,
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(imageVector = Icons.Rounded.Link, contentDescription = null)
                                Text(if (state.isLoading) "Liste okunuyor..." else "Listeyi getir")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = viewModel::onAddLinkClicked,
                            enabled = !state.isLoading,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(imageVector = Icons.Rounded.AddLink, contentDescription = null)
                                Text("Bağlantıyı taslak olarak ekle")
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "Doğrudan ses bağlantısı (mp3, m4a, wav, ogg)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Yalnızca indirme hakkına sahip olduğunuz dosyaları ekleyin. " +
                                "YouTube adresleri ses indirmesi için kabul edilmez; liste okuma yukarıdaki alandadır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = state.directAudioUrl,
                            onValueChange = viewModel::onDirectAudioUrlChanged,
                            label = { Text("Ses dosyası URL'si") },
                            placeholder = { Text("https://ornek.com/ses.mp3") },
                            singleLine = true,
                            isError = state.directAudioError != null,
                            supportingText = {
                                val error = state.directAudioError
                                if (error != null) {
                                    Text(directAudioErrorMessage(error))
                                } else {
                                    Text("HTTP/HTTPS · mp3, m4a, wav veya ogg")
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = viewModel::onAddDirectAudioClicked,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(imageVector = Icons.Rounded.MusicNote, contentDescription = null)
                                Text("Ses bağlantısını kuyruğa ekle")
                            }
                        }
                    }

                    if (state.isLoading) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Spacer(Modifier.size(12.dp))
                                Text("Oynatma listesi okunuyor...")
                            }
                        }
                    }

                    state.fetchError?.let { fetchError ->
                        item {
                            ApiErrorCard(
                                error = fetchError,
                                detail = state.fetchErrorDetail,
                            )
                        }
                    }

                    if (state.drafts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Eklenen taslaklar (${state.drafts.size})",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        itemsIndexed(
                            items = state.drafts,
                            key = { index, link -> PlaylistRowKeys.draftKey(index, link.url) },
                            contentType = { _, _ -> "draft" },
                        ) { _, link ->
                            DraftLinkCard(link = link)
                        }
                    }

                    val playlist = state.playlist
                    if (playlist != null) {
                        item {
                            PlaylistHeaderCard(
                                title = playlist.title,
                                channelTitle = playlist.channelTitle,
                                thumbnailUrl = playlist.thumbnailUrl,
                                trackCount = playlist.tracks.size,
                            )
                            if (state.restoredFromStore) {
                                Text(
                                    text = "Son liste cihazda saklanan kopyadan geri yüklendi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = viewModel::onClearLastPlaylist) {
                                    Text("Son listeyi temizle")
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${state.selectedVideoIds.size} / ${playlist.tracks.size} seçili",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Row {
                                    TextButton(onClick = viewModel::onSelectAll) {
                                        Text("Tümünü seç")
                                    }
                                    TextButton(onClick = viewModel::onClearSelection) {
                                        Text("Seçimleri kaldır")
                                    }
                                }
                            }
                        }
                        itemsIndexed(
                            items = playlist.tracks,
                            key = { index, track -> PlaylistRowKeys.trackKey(index, track.videoId) },
                            contentType = { _, _ -> "track" },
                        ) { _, track ->
                            TrackRow(
                                title = track.title,
                                channelTitle = track.channelTitle,
                                duration = formatDuration(track.durationMillis),
                                thumbnailUrl = track.thumbnailUrl,
                                selected = track.videoId in state.selectedVideoIds,
                                onToggle = { viewModel.onToggleTrack(track.videoId) },
                            )
                        }
                        item {
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = viewModel::onEnqueueSelected,
                                enabled = state.selectedVideoIds.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text("Seçilenleri kuyruğa aktar (${state.selectedVideoIds.size})")
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(4.dp))
                        ComingSoonNote(
                            text = "Liste okuma YouTube Data API ile yapılır. YouTube ses indirmesi ve DRM/kısıt aşımı içermez; " +
                                "indirme altyapısı yalnızca izinli kaynakları destekleyecektir.",
                        )
                    }
                }
                SnackbarHost(hostState = snackbarHostState)
            }
        }
    }
}

@Composable
private fun DraftLinkCard(link: PlaylistLink, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("YouTube listesi", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = link.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PlaylistHeaderCard(
    title: String,
    channelTitle: String,
    thumbnailUrl: String?,
    trackCount: Int,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumbnail(thumbnailUrl, size = 56.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$channelTitle · $trackCount parça",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TrackRow(
    title: String,
    channelTitle: String,
    duration: String,
    thumbnailUrl: String,
    selected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
            Thumbnail(thumbnailUrl, size = 48.dp)
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$channelTitle · $duration",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Thumbnail(url: String?, size: Dp, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = modifier.size(size),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    } else {
        val context = LocalContext.current
        val density = LocalDensity.current.density
        val targetPx = (size.value * density).toInt().coerceAtLeast(1)
        // İstek yalnızca URL/ölçü değiştiğinde yeniden oluşturulur; kaydırmada tekrar indirme olmaz.
        val request = remember(url, targetPx) {
            ImageRequest.Builder(context)
                .data(url)
                .size(targetPx, targetPx)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp)),
        )
    }
}

@Composable
private fun ApiErrorCard(
    error: PlaylistFetchError,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Liste okunamadı",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = fetchErrorMessage(error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            if (error == PlaylistFetchError.API_KEY_MISSING) {
                Text(
                    text = "Kurulum: local.properties dosyasına YOUTUBE_API_KEY=anahtarınız satırını ekleyin " +
                        "veya YOUTUBE_API_KEY ortam değişkenini tanımlayın. Anahtar kaynak koda yazılmaz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            if (!detail.isNullOrBlank() && error != PlaylistFetchError.API_KEY_MISSING) {
                Text(
                    text = detail.take(220),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun errorMessage(error: PlaylistUrlError): String = stringResource(
    when (error) {
        PlaylistUrlError.EMPTY -> R.string.error_url_empty
        PlaylistUrlError.INVALID_SCHEME -> R.string.error_url_scheme
        PlaylistUrlError.UNSUPPORTED_HOST -> R.string.error_url_host
        PlaylistUrlError.MISSING_PLAYLIST_ID -> R.string.error_url_playlist_id
    },
)

private fun directAudioErrorMessage(error: DirectAudioUrlError): String = when (error) {
    DirectAudioUrlError.EMPTY -> "Bir ses dosyası bağlantısı girin."
    DirectAudioUrlError.INVALID_SCHEME -> "Bağlantı http:// veya https:// ile başlamalıdır."
    DirectAudioUrlError.YOUTUBE_NOT_ALLOWED ->
        "YouTube adresleri ses indirmesi için kullanılamaz. Liste okumak için yukarıdaki alanı kullanın."
    DirectAudioUrlError.UNSUPPORTED_FORMAT ->
        "Yalnızca mp3, m4a, wav ve ogg uzantılı doğrudan ses bağlantıları desteklenir."
}

private fun fetchErrorMessage(error: PlaylistFetchError): String = when (error) {
    PlaylistFetchError.API_KEY_MISSING -> "YouTube Data API anahtarı yapılandırılmamış."
    PlaylistFetchError.INVALID_URL -> "Geçerli bir YouTube liste bağlantısı girin."
    PlaylistFetchError.EMPTY_PLAYLIST -> "Liste bulunamadı veya erişilemiyor."
    PlaylistFetchError.NETWORK -> "Ağ bağlantısı kurulamadı."
    PlaylistFetchError.API_ERROR -> "YouTube Data API isteği başarısız oldu."
    PlaylistFetchError.MALFORMED_RESPONSE -> "API yanıtı okunamadı."
}

@Preview(showBackground = true)
@Composable
private fun PlaylistLinkScreenPreview() {
    Mp3Theme {
        PlaylistLinkScreen(
            viewModel = PlaylistLinkViewModel(
                playlistRepository = InMemoryPlaylistRepository(),
                queueRepository = InMemoryQueueRepository(),
                validatePlaylistUrl = ValidatePlaylistUrlUseCase(),
            ),
            onBack = {},
        )
    }
}
