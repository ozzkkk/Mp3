package com.ozzkkk.mp3topluindirici

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ozzkkk.mp3topluindirici.di.AppContainer
import com.ozzkkk.mp3topluindirici.di.DefaultAppContainer
import com.ozzkkk.mp3topluindirici.di.rememberAppViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.SettingsViewModel
import com.ozzkkk.mp3topluindirici.ui.navigation.Mp3Navigation
import com.ozzkkk.mp3topluindirici.ui.theme.Mp3Theme

@Composable
fun Mp3App(
    container: AppContainer = remember { DefaultAppContainer() },
) {
    val settingsViewModel = rememberAppViewModel(container) { appContainer ->
        SettingsViewModel(appContainer.appPreferencesRepository)
    }
    val themeMode by settingsViewModel.themeMode.collectAsStateWithLifecycle()
    val queueItems by container.queueRepository.observeItems()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    Mp3Theme(themeMode = themeMode) {
        Mp3Navigation(
            container = container,
            themeMode = themeMode,
            onThemeModeChange = settingsViewModel::setThemeMode,
            queueCount = queueItems.size,
        )
    }
}
