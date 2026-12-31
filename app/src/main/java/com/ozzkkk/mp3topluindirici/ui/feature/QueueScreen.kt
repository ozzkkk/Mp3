package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryQueueRepository
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus
import com.ozzkkk.mp3topluindirici.domain.model.QueueStatusFilter
import com.ozzkkk.mp3topluindirici.ui.theme.Mp3Theme

@Composable
fun QueueScreen(
    viewModel: QueueViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val visibleItems by viewModel.visibleItems.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val failedCount by viewModel.failedCount.collectAsStateWithLifecycle()
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            viewModel.onMessageShown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    SectionScaffold(
        title = "Toplu işlem kuyruğu",
        onBack = onBack,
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QueueStatusFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { viewModel.setFilter(option) },
                            label = { Text(filterLabel(option)) },
                        )
                    }
                }
            }

            if (items.isNotEmpty()) {
                item {
                    QueueControlCard(
                        counts = counts,
                        onStart = viewModel::onStartAll,
                        onPause = viewModel::onPauseAll,
                        onResume = viewModel::onResumeAll,
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${visibleItems.size} / ${items.size} işlem" +
                                if (failedCount > 0) " · $failedCount başarısız" else "",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (failedCount > 0) {
                            TextButton(onClick = viewModel::retryAllFailed) {
                                Text("Tümünü yeniden dene")
                            }
                        }
                    }
                }
            }

            if (visibleItems.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = if (filter == QueueStatusFilter.ALL) "Kuyruk boş" else "Bu durumda işlem yok",
                        description = if (filter == QueueStatusFilter.ALL) {
                            "YouTube listesi seçtiğiniz parçaları kuyruğa aktardığınızda işlemler burada görünecek. " +
                                "Kuyruk bilgileri Room veritabanında saklanır."
                        } else {
                            "Seçili durum filtresine uyan kuyruk işlemi bulunmuyor."
                        },
                    )
                }
            } else {
                items(items = visibleItems, key = { it.id }) { queueItem ->
                    QueueItemCard(
                        item = queueItem,
                        onRetry = { viewModel.retry(queueItem.id) },
                        onDelete = { viewModel.delete(queueItem.id) },
                    )
                }
                item {
                    ComingSoonNote(
                        text = "Kuyruk durumu Room'da saklanır, işlemler WorkManager ile arka planda yürütülür. " +
                            "Gerçek yürütme yalnızca indirme izni doğrulanmış yerel ses dosyalarında çalışır; " +
                            "YouTube ses indirmesi bu sürümde desteklenmez.",
                    )
                }
            }
        }
        }
        SnackbarHost(hostState = snackbarHostState)
    }
}

/** Kuyruk kontrol kartı: gerçek veritabanı sayaçları + Başlat / Duraklat / Devam et. */
@Composable
private fun QueueControlCard(
    counts: QueueCounts,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Kuyruk durumu",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CountBadge("Bekleyen", counts.pending, Modifier.weight(1f))
                CountBadge("İşlenen", counts.running, Modifier.weight(1f))
                CountBadge("Tamamlanan", counts.completed, Modifier.weight(1f))
                CountBadge("Başarısız", counts.failed, Modifier.weight(1f))
            }
            if (counts.paused > 0) {
                Text(
                    text = "${counts.paused} işlem duraklatıldı",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinearProgressIndicator(
                    progress = { counts.progressPercent / 100f },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "%${counts.progressPercent}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onStart,
                    enabled = counts.hasStartable,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Başlat")
                }
                OutlinedButton(
                    onClick = onPause,
                    enabled = counts.hasActive,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Duraklat")
                }
                OutlinedButton(
                    onClick = onResume,
                    enabled = counts.hasPaused,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Devam et")
                }
            }
        }
    }
}

@Composable
private fun CountBadge(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QueueItemCard(
    item: QueueItem,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QueueThumbnail(item.thumbnailUrl)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = listOfNotNull(
                        item.channelTitle,
                        formatDuration(item.durationMillis).takeIf { it != "--:--" },
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AssistChip(onClick = {}, label = { Text(statusLabel(item.status)) })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinearProgressIndicator(
                    progress = { item.progress / 100f },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                Text(
                    text = "%${item.progress}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!item.errorMessage.isNullOrBlank() &&
                (item.status == QueueItemStatus.FAILED || item.status == QueueItemStatus.PAUSED)
            ) {
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == QueueItemStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (item.retryCount > 0) {
                        "Deneme sayısı: ${item.retryCount + 1}"
                    } else {
                        when (item.status) {
                            QueueItemStatus.PLANNED -> "İşlem bekliyor"
                            QueueItemStatus.WAITING -> "Sıraya alındı"
                            QueueItemStatus.RUNNING -> "İşleniyor..."
                            QueueItemStatus.COMPLETED -> "Tamamlandı"
                            QueueItemStatus.FAILED -> "Başarısız"
                            QueueItemStatus.PAUSED -> "Duraklatıldı"
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                    if (item.status == QueueItemStatus.FAILED) {
                        TextButton(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("Yeniden dene")
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Kuyruktan kaldır",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueThumbnail(url: String?, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = modifier.size(48.dp),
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
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun QueueScreenPreview() {
    Mp3Theme {
        QueueScreen(
            viewModel = QueueViewModel(InMemoryQueueRepository()),
            onBack = {},
        )
    }
}
