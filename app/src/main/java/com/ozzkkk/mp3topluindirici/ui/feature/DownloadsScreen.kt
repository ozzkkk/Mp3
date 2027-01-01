package com.ozzkkk.mp3topluindirici.ui.feature

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.domain.model.DownloadedAudio
import com.ozzkkk.mp3topluindirici.ui.theme.Mp3Theme

/**
 * İndirilenler ekranı: cihaz kitaplığındaki (MediaStore) **gerçek** dosyalar listelenir.
 * Liste boşsa bu gerçekten "henüz indirme yok" anlamına gelir; örnek/uydurma kayıt gösterilmez.
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var playError by remember { mutableStateOf<String?>(null) }

    SectionScaffold(
        title = "İndirilenler",
        onBack = onBack,
        modifier = modifier,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "${downloads.size} dosya",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Müzik/Mp3 Toplu İndirici",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = viewModel::refresh, enabled = !isRefreshing) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(if (isRefreshing) "Yenileniyor..." else "Yenile")
                    }
                }
            }

            if (downloads.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.DownloadDone,
                        title = "Henüz indirilen ses yok",
                        description = "Doğrudan ses bağlantısı ekranından bir indirme başlatın. " +
                            "Tamamlanan dosyalar Müzik klasörüne kaydedilir ve burada listelenir.",
                    )
                }
            }

            items(items = downloads, key = { it.id }) { file ->
                DownloadedRow(
                    file = file,
                    onPlay = { playError = playAudio(context, file) },
                )
            }

            val error = playError
            if (error != null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                        ),
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadedRow(
    file: DownloadedAudio,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        file.formatLabel ?: "Ses dosyası",
                        if (file.sizeBytes > 0L) formatFileSize(file.sizeBytes) else null,
                        file.folderPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onPlay) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text("Oynat")
            }
        }
    }
}

/** Dosyayı cihazın ses oynatıcısıyla açar; başarısızsa kullanıcıya gösterilecek mesajı döndürür. */
private fun playAudio(context: Context, file: DownloadedAudio): String? {
    val uri = file.contentUri?.takeIf { it.isNotBlank() }
        ?: return "\"${file.displayName}\" için dosya adresi bulunamadı. Listeyi yenileyip tekrar deneyin."
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(uri), file.mimeType ?: "audio/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent) }.exceptionOrNull()?.let {
        "Dosyayı açacak bir oynatıcı bulunamadı."
    }
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenPreview() {
    Mp3Theme {
        DownloadsScreen(
            viewModel = DownloadsViewModel(
                object : com.ozzkkk.mp3topluindirici.data.repository.DownloadsRepository {
                    private val flow = kotlinx.coroutines.flow.MutableStateFlow(
                        listOf(
                            DownloadedAudio(
                                id = "1",
                                displayName = "ornek.mp3",
                                sizeBytes = 4_400_000L,
                                formatLabel = "MP3",
                                folderPath = "Music/Mp3 Toplu Indirici",
                            ),
                        ),
                    )
                    override fun observeDownloads() = flow
                },
            ),
            onBack = {},
        )
    }
}
