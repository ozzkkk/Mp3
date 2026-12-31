package com.ozzkkk.mp3topluindirici.ui.feature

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
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.domain.model.QueueItem
import com.ozzkkk.mp3topluindirici.domain.model.QueueItemStatus

@Composable
fun QueueScreen(
    viewModel: QueueViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items by viewModel.items.collectAsStateWithLifecycle()

    SectionScaffold(
        title = "Toplu işlem kuyruğu",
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
            if (items.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        title = "Kuyruk boş",
                        description = "YouTube liste bağlantısı eklediğinizde taslak işlemler burada görünecek. Gerçek indirme ve dönüştürme sonraki aşamada başlatılır.",
                    )
                }
            } else {
                item {
                    Text(
                        text = "Taslak işlemler (${items.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(items = items, key = { it.id }) { queueItem ->
                    QueueItemCard(item = queueItem)
                }
                item {
                    ComingSoonNote(
                        text = "Kuyruk işleme motoru henüz etkin değildir; kayıtlar yalnızca planlanmış taslak olarak tutulur.",
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueItemCard(item: QueueItem, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                item.sourceUrl?.let { url ->
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AssistChip(onClick = {}, label = { Text(statusLabel(item.status)) })
        }
    }
}

private fun statusLabel(status: QueueItemStatus): String = when (status) {
    QueueItemStatus.PLANNED -> "Planlandı"
    QueueItemStatus.WAITING -> "Beklemede"
    QueueItemStatus.RUNNING -> "İşleniyor"
    QueueItemStatus.COMPLETED -> "Tamamlandı"
    QueueItemStatus.FAILED -> "Başarısız"
}
