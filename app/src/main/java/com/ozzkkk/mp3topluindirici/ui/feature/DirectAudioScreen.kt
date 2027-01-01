package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbe
import com.ozzkkk.mp3topluindirici.data.download.AudioLinkProbeResult
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.ui.theme.Mp3Theme

/**
 * 5. aşama: **Doğrudan ses bağlantısı** ekranı.
 *
 * YouTube liste okuma akışından tamamen ayrıdır. Kullanıcı mp3/m4a/wav/ogg bağlantısını yapıştırır,
 * bağlantı doğrulanır ve sunucudan gerçek dosya bilgisi okunur; onay verilirse mevcut Room +
 * WorkManager kuyruğuna eklenir ve 4. aşamadaki indirme motoru çalışır. İlerleme yalnızca
 * Room'daki gerçek yüzde değerinden gösterilir.
 */
@Composable
fun DirectAudioScreen(
    viewModel: DirectAudioViewModel,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    SectionScaffold(
        title = "Doğrudan ses bağlantısı",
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
                Text(
                    text = "Ses dosyası bağlantısını yapıştırın",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Yalnızca indirme hakkına sahip olduğunuz dosyaların doğrudan " +
                        "HTTP/HTTPS bağlantısını ekleyin. YouTube bağlantıları burada kabul edilmez.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                OutlinedTextField(
                    value = state.url,
                    onValueChange = viewModel::onUrlChanged,
                    label = { Text("Ses dosyası URL'si") },
                    placeholder = { Text("https://ornek.com/sarki.mp3") },
                    singleLine = true,
                    isError = state.urlError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = {
                        val error = state.urlError
                        if (error != null) {
                            Text(directAudioErrorMessage(error))
                        } else {
                            Text("HTTP/HTTPS · mp3, m4a, wav veya ogg")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                OutlinedButton(
                    onClick = viewModel::onCheckLinkClicked,
                    enabled = !state.isChecking,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(imageVector = Icons.Rounded.Link, contentDescription = null)
                        Text(if (state.isChecking) "Bağlantı kontrol ediliyor..." else "Bağlantıyı kontrol et")
                    }
                }
            }

            if (state.isChecking) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "Sunucudan dosya bilgisi okunuyor...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.checkedLink != null) {
                item {
                    LinkInfoCard(
                        fileName = state.fileName,
                        formatLabel = state.format?.label,
                        sizeBytes = state.sizeBytes,
                        acceptsRanges = state.probe?.acceptsRanges == true,
                    )
                }
            }

            val probeError = state.probeError
            if (probeError != null) {
                item { ErrorCard(text = "$probeError Yine de indirmeyi başlatabilirsiniz.") }
            }

            item {
                Button(
                    onClick = viewModel::onDownloadClicked,
                    enabled = state.canDownload,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(imageVector = Icons.Rounded.CloudDownload, contentDescription = null)
                        Text(if (state.isEnqueuing) "Kuyruğa ekleniyor..." else "İndirmeyi başlat")
                    }
                }
            }

            val message = state.message
            if (message != null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = viewModel::onMessageShown) { Text("Tamam") }
                                TextButton(onClick = onOpenQueue) {
                                    Icon(
                                        imageVector = Icons.Rounded.QueueMusic,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.size(4.dp))
                                    Text("Kuyruğu aç")
                                }
                            }
                        }
                    }
                }
            }

            val item = state.item
            if (item != null) {
                item(key = "durum") {
                    ItemStatusCard(
                        item = item,
                        onRetry = viewModel::onRetryClicked,
                        onOpenDownloads = onOpenDownloads,
                    )
                }
            }

            item {
                ComingSoonNote(
                    text = "YouTube liste okuma ayrı ekranda çalışmaya devam eder; YouTube ses indirmesi " +
                        "ve DRM/kısıt aşımı bu sürümde yoktur. İndirilen dosyalar Müzik/Mp3 Toplu İndirici " +
                        "klasörüne kaydedilir.",
                )
            }
        }
    }
}

@Composable
private fun LinkInfoCard(
    fileName: String?,
    formatLabel: String?,
    sizeBytes: Long?,
    acceptsRanges: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "Bağlantı bilgisi (sunucudan okundu)", style = MaterialTheme.typography.titleSmall)
            InfoRow(label = "Dosya adı", value = fileName ?: "Bilinmiyor")
            InfoRow(label = "Biçim", value = formatLabel ?: "Bilinmiyor")
            InfoRow(label = "Boyut", value = formatFileSize(sizeBytes ?: 0L))
            InfoRow(
                label = "Kaldığı yerden devam",
                value = if (acceptsRanges) "Destekleniyor" else "Sunucu bildirmedi",
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ItemStatusCard(
    item: QueueItem,
    onRetry: () -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "İndirme durumu", style = MaterialTheme.typography.titleSmall)
                Text(text = statusLabel(item.status), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.status == QueueItemStatus.RUNNING ||
                item.status == QueueItemStatus.PAUSED ||
                item.status == QueueItemStatus.WAITING ||
                item.status == QueueItemStatus.PLANNED
            ) {
                LinearProgressIndicator(
                    progress = { item.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "%${item.progress} · gerçek indirme verisi",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (item.status == QueueItemStatus.COMPLETED) {
                Text(
                    text = "Dosya Müzik/Mp3 Toplu İndirici klasörüne kaydedildi.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val error = item.errorMessage
            if (item.status == QueueItemStatus.FAILED && error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (item.retryCount > 0) {
                Text(
                    text = "Yeniden deneme sayısı: ${item.retryCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.status == QueueItemStatus.FAILED ||
                    item.status == QueueItemStatus.PAUSED
                ) {
                    TextButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("Yeniden dene")
                    }
                }
                if (item.status == QueueItemStatus.COMPLETED) {
                    TextButton(onClick = onOpenDownloads) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("İndirilenleri aç")
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DirectAudioScreenPreview() {
    Mp3Theme {
        DirectAudioScreen(
            viewModel = DirectAudioViewModel(
                queueRepository = InMemoryQueueRepository(),
                probe = object : AudioLinkProbe {
                    override suspend fun probe(url: String) = AudioLinkProbeResult(
                        finalUrl = url,
                        contentType = "audio/mpeg",
                        fileName = "ornek.mp3",
                        sizeBytes = 4_400_000L,
                        acceptsRanges = true,
                    )
                },
            ),
            onBack = {},
        )
    }
}
