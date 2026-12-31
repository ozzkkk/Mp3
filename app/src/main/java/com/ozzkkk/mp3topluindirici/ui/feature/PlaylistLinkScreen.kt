package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.R
import com.ozzkkk.mp3topluindirici.domain.model.PlaylistLink
import com.ozzkkk.mp3topluindirici.domain.usecase.PlaylistUrlError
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

    SectionScaffold(
        title = "YouTube liste bağlantısı ekle",
        onBack = onBack,
        modifier = modifier,
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Text(
                        text = "Liste bağlantısını yapıştırın",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Bağlantı yalnızca biçim açısından doğrulanır; bu aşamada indirme başlatılmaz.",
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
                        onClick = viewModel::onAddLinkClicked,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        androidx.compose.foundation.layout.Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Rounded.AddLink,
                                contentDescription = null,
                            )
                            Text("Kuyruğa taslak ekle")
                        }
                    }
                }

                if (state.drafts.isNotEmpty()) {
                    item {
                        Text(
                            text = "Eklenen taslaklar (${state.drafts.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(items = state.drafts, key = { it.url }) { link ->
                        DraftLinkCard(link = link)
                    }
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    ComingSoonNote(
                        text = "Liste içeriğini okuma ve toplu indirme, sonraki geliştirme aşamasında eklenecektir.",
                    )
                }
            }
            SnackbarHost(hostState = snackbarHostState)
        }
    }
}

@Composable
private fun DraftLinkCard(link: PlaylistLink, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "YouTube listesi",
                    style = MaterialTheme.typography.titleMedium,
                )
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
private fun errorMessage(error: PlaylistUrlError): String = stringResource(
    when (error) {
        PlaylistUrlError.EMPTY -> R.string.error_url_empty
        PlaylistUrlError.INVALID_SCHEME -> R.string.error_url_scheme
        PlaylistUrlError.UNSUPPORTED_HOST -> R.string.error_url_host
        PlaylistUrlError.MISSING_PLAYLIST_ID -> R.string.error_url_playlist_id
    },
)

@Preview(showBackground = true)
@Composable
private fun PlaylistLinkScreenPreview() {
    Mp3Theme {
        PlaylistLinkScreen(
            viewModel = PlaylistLinkViewModel(
                playlistRepository = com.ozzkkk.mp3topluindirici.data.repository.InMemoryPlaylistRepository(),
                queueRepository = com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository(),
                validatePlaylistUrl = com.ozzkkk.mp3topluindirici.domain.usecase.ValidatePlaylistUrlUseCase(),
            ),
            onBack = {},
        )
    }
}
