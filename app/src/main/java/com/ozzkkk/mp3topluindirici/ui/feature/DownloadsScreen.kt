package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.DownloadDone,
                    title = "Henüz indirilen ses yok",
                    description = "Tamamlanan MP3 dosyaları burada listelenecek. İndirme ve dönüştürme motoru sonraki aşamada eklenecektir.",
                )
            }
            item {
                ComingSoonNote(
                    text = "Dosya kaydetme konumu ve indirilenleri yeniden adlandırma seçenekleri ileride eklenecek.",
                )
            }
        }
    }
}
