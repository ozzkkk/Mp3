package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun LocalAudioScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                EmptyStateCard(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Henüz dosya gösterilmiyor",
                    description = "Cihazınızdaki MP3 ve diğer ses dosyalarını listeleme, dosya izinleriyle birlikte sonraki aşamada eklenecektir.",
                )
            }
            item {
                ComingSoonNote(
                    text = "Bu ekran, ileride yerel dosya seçimi, toplu dönüştürme ve ses düzenleme akışlarının başlangıç noktası olacak.",
                )
            }
        }
    }
}
