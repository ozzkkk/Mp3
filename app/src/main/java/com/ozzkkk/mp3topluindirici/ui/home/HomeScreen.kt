package com.ozzkkk.mp3topluindirici.ui.home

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ozzkkk.mp3topluindirici.ui.theme.Mp3Theme

/** Ana ekrandaki yedi menü girişi. */
enum class HomeMenuItem(
    val route: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val iconTint: Color,
) {
    PLAYLIST_LINK(
        route = "playlist_link",
        title = "YouTube liste bağlantısı ekle",
        description = "Liste URL'sini doğrula ve kuyruğa hazırla",
        icon = Icons.Rounded.Link,
        iconTint = Color(0xFFE11D48),
    ),
    DIRECT_AUDIO(
        route = "direct_audio",
        title = "Doğrudan ses bağlantısı",
        description = "MP3, M4A, WAV, OGG bağlantısını indir",
        icon = Icons.Rounded.CloudDownload,
        iconTint = Color(0xFF0EA5E9),
    ),
    LOCAL_AUDIO(
        route = "local_audio",
        title = "Yerel ses dosyaları",
        description = "Cihazdaki ses dosyalarını yönet",
        icon = Icons.Rounded.FolderOpen,
        iconTint = Color(0xFF2563EB),
    ),
    QUEUE(
        route = "queue",
        title = "Toplu işlem kuyruğu",
        description = "Sıraya alınan işlemleri izle",
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        iconTint = Color(0xFF7C3AED),
    ),
    DOWNLOADS(
        route = "downloads",
        title = "İndirilenler",
        description = "Tamamlanan ses dosyalarına göz at",
        icon = Icons.Rounded.DownloadDone,
        iconTint = Color(0xFF0D9488),
    ),
    AUDIO_SETTINGS(
        route = "audio_settings",
        title = "Ses ayarları",
        description = "Format, kalite ve çıkış tercihleri",
        icon = Icons.Rounded.GraphicEq,
        iconTint = Color(0xFFD97706),
    ),
    SETTINGS(
        route = "settings",
        title = "Ayarlar",
        description = "Görünüm ve uygulama bilgileri",
        icon = Icons.Rounded.Settings,
        iconTint = Color(0xFF475569),
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit,
    queueCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MP3 Toplu İndirici",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "Toplu ses yönetimi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    AssistChip(
                        onClick = {},
                        label = { Text("5. Aşama") },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(2) }) {
                Column {
                    Text(
                        text = "Menüler",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "İhtiyacınız olan işlemi seçin",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            items(items = HomeMenuItem.entries, key = { it.route }) { menu ->
                MenuCard(
                    item = menu,
                    badgeCount = if (menu == HomeMenuItem.QUEUE) queueCount else 0,
                    onClick = { onNavigate(menu.route) },
                )
            }

            item(span = { GridItemSpan(2) }) {
                Spacer(Modifier.height(4.dp))
                PhaseNotice()
            }
        }
    }
}

@Composable
private fun MenuCard(
    item: HomeMenuItem,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = item.iconTint.copy(alpha = 0.12f),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = item.iconTint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                if (badgeCount > 0) {
                    AssistChip(
                        onClick = {},
                        label = { Text(badgeCount.toString()) },
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PhaseNotice(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "İndirme etkin",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = "İzinli doğrudan ses bağlantıları gerçekten indirilir ve Müzik/Mp3 Toplu " +
                        "İndirici klasörüne kaydedilir. YouTube yalnızca liste okumak için kullanılır; " +
                        "ses indirmesi ve DRM/kısıt aşımı yoktur.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    Mp3Theme {
        HomeScreen(onNavigate = {}, queueCount = 2)
    }
}
