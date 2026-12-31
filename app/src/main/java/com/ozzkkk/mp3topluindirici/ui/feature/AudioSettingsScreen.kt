package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality

@Composable
fun AudioSettingsScreen(
    viewModel: AudioSettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    SectionScaffold(
        title = "Ses ayarları",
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
                SettingsSection(title = "Çıkış biçimi") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioFormat.entries.forEach { format ->
                            FilterChip(
                                selected = settings.outputFormat == format,
                                onClick = { viewModel.setFormat(format) },
                                label = { Text(format.label) },
                            )
                        }
                    }
                }
            }
            item {
                SettingsSection(title = "Ses kalitesi") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioQuality.entries.forEach { quality ->
                            FilterChip(
                                selected = settings.quality == quality,
                                onClick = { viewModel.setQuality(quality) },
                                label = { Text(quality.label) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            item {
                SettingsSection(title = "İşlem tercihleri") {
                    SwitchRow(
                        title = "Ses düzeyini normalize et",
                        subtitle = "Parçalar arası ses seviyesini dengeler",
                        checked = settings.normalizeVolume,
                        onCheckedChange = viewModel::setNormalize,
                    )
                    SwitchRow(
                        title = "Var olan dosyaların üzerine yaz",
                        subtitle = "Aynı adlı çıktı dosyalarını günceller",
                        checked = settings.overwriteExisting,
                        onCheckedChange = viewModel::setOverwrite,
                    )
                }
            }
            item {
                ComingSoonNote(
                    text = "Bu tercihler geçici olarak bellekte tutulur. Dönüştürme motoru ve kalıcı kayıt sonraki aşamada eklenecektir.",
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
