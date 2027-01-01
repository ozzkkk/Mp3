package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus

/**
 * 6. aşama: cihazdaki **kullanıcıya ait** ses dosyalarını MP3'e dönüştürme ekranı.
 *
 * Dosyalar Storage Access Framework ile seçilir; dönüştürme mevcut kuyruk motorunda çalışır ve
 * çıktı Müzik klasörüne kaydedilir. Ayarlar ekranındaki çıkış biçimi/kalite burada uygulanır.
 */
@Composable
fun LocalAudioScreen(
    viewModel: LocalAudioViewModel,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> viewModel.onFilesPicked(uris) }

    SectionScaffold(
        title = "Yerel ses dosyaları",
        onBack = onBack,
        modifier = modifier,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Dosya seç ve MP3'e dönüştür",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Yalnızca kendi cihazınızdaki, seçtiğiniz dosyalar işlenir. " +
                                "Çıktı, ses ayarlarındaki biçim ve kaliteye göre Müzik klasörüne kaydedilir.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (state.conversionEnabled) {
                                "Çıkış: MP3 · ${state.settings.quality.label}"
                            } else {
                                "Çıkış biçimi MP3 değil (${state.settings.outputFormat.label}); " +
                                    "dönüştürme yapılmaz. Ses ayarlarından MP3 seçin."
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = state.encoderVersion?.let { "MP3 kodlayıcı: LAME $it (LGPL-2.0)" }
                                ?: "MP3 kodlayıcı bu derlemede yüklenemedi; dönüştürme başlatılamaz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { picker.launch(arrayOf("audio/*")) },
                                enabled = !state.isImporting,
                            ) {
                                Text("Dosya seç")
                            }
                            TextButton(onClick = onOpenQueue) {
                                Text("Kuyruğa git")
                            }
                            if (state.isImporting) {
                                CircularProgressIndicator(modifier = Modifier.padding(start = 4.dp))
                            }
                        }
                        if (state.items.any { it.canStart }) {
                            TextButton(onClick = viewModel::onStartClicked) {
                                Text("Bekleyen dönüştürmeleri başlat")
                            }
                        }
                    }
                }
            }

            state.message?.let { message ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::onMessageShown) { Text("Tamam") }
                        }
                    }
                }
            }

            if (state.items.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Henüz dosya eklenmedi",
                        description = "Yukarıdaki \"Dosya seç\" düğmesiyle M4A, WAV, OGG veya MP3 " +
                            "dosyalarınızı seçin; kuyruğa eklenip MP3'e dönüştürülür.",
                    )
                }
            } else {
                items(state.items, key = { it.id }) { item ->
                    LocalConversionRow(
                        item = item,
                        onRetry = { viewModel.onRetryClicked(item.id) },
                    )
                }
            }

            item {
                ComingSoonNote(
                    text = "Not: Dönüştürülen dosya Müzik/Mp3 Toplu İndirici klasörüne kaydedilir. " +
                        "İşlem iptal edilirse yarım kalan dosya silinir.",
                )
            }
        }
    }
}

@Composable
private fun LocalConversionRow(
    item: QueueItem,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = "${statusLabel(item.status)} · ${item.progress}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.status == QueueItemStatus.RUNNING) {
                LinearProgressIndicator(
                    progress = { item.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item.errorMessage?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (item.status == QueueItemStatus.FAILED) {
                TextButton(onClick = onRetry) { Text("Yeniden dene") }
            }
        }
    }
}

private fun statusLabel(status: QueueItemStatus): String = when (status) {
    QueueItemStatus.PLANNED -> "Sırada"
    QueueItemStatus.WAITING -> "Zamanlandı"
    QueueItemStatus.RUNNING -> "Dönüştürülüyor"
    QueueItemStatus.COMPLETED -> "Tamamlandı"
    QueueItemStatus.FAILED -> "Başarısız"
    QueueItemStatus.PAUSED -> "Duraklatıldı"
}
