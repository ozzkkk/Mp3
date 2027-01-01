package com.ozzkkk.mp3topluindirici.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ozzkkk.mp3topluindirici.di.AppContainer
import com.ozzkkk.mp3topluindirici.di.rememberAppViewModel
import com.ozzkkk.mp3topluindirici.domain.model.AppThemeMode
import com.ozzkkk.mp3topluindirici.ui.feature.AudioSettingsScreen
import com.ozzkkk.mp3topluindirici.ui.feature.AudioSettingsViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.DirectAudioScreen
import com.ozzkkk.mp3topluindirici.ui.feature.DirectAudioViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.DownloadsScreen
import com.ozzkkk.mp3topluindirici.ui.feature.DownloadsViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.LocalAudioScreen
import com.ozzkkk.mp3topluindirici.ui.feature.LocalAudioViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.PlaylistLinkScreen
import com.ozzkkk.mp3topluindirici.ui.feature.PlaylistLinkViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.QueueScreen
import com.ozzkkk.mp3topluindirici.ui.feature.QueueViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.SettingsScreen
import com.ozzkkk.mp3topluindirici.ui.home.HomeMenuItem
import com.ozzkkk.mp3topluindirici.ui.home.HomeScreen

const val HOME_ROUTE = "home"

/** Uygulama içi gezinme: ana ekran ve yedi menü bölümü. */
@Composable
fun Mp3Navigation(
    container: AppContainer,
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    queueCount: Int,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = HOME_ROUTE,
        modifier = modifier,
    ) {
        composable(HOME_ROUTE) {
            HomeScreen(
                onNavigate = navController::navigate,
                queueCount = queueCount,
            )
        }

        composable(HomeMenuItem.PLAYLIST_LINK.route) {
            val viewModel = rememberAppViewModel(container) { appContainer ->
                PlaylistLinkViewModel(
                    playlistRepository = appContainer.playlistRepository,
                    queueRepository = appContainer.queueRepository,
                    validatePlaylistUrl = appContainer.validatePlaylistUrl,
                    youtubePlaylistRepository = appContainer.youtubePlaylistRepository,
                    queueEngine = appContainer.queueEngine,
                    lastPlaylistStore = appContainer.lastPlaylistStore,
                )
            }
            PlaylistLinkScreen(viewModel = viewModel, onBack = navController::popBackStack)
        }

        composable(HomeMenuItem.DIRECT_AUDIO.route) {
            val viewModel = rememberAppViewModel(container) { appContainer ->
                DirectAudioViewModel(
                    queueRepository = appContainer.queueRepository,
                    probe = appContainer.audioLinkProbe,
                    queueEngine = appContainer.queueEngine,
                )
            }
            DirectAudioScreen(
                viewModel = viewModel,
                onBack = navController::popBackStack,
                onOpenQueue = { navController.navigate(HomeMenuItem.QUEUE.route) },
                onOpenDownloads = { navController.navigate(HomeMenuItem.DOWNLOADS.route) },
            )
        }

        composable(HomeMenuItem.LOCAL_AUDIO.route) {
            val viewModel = rememberAppViewModel(container) { appContainer ->
                LocalAudioViewModel(
                    queueRepository = appContainer.queueRepository,
                    importer = appContainer.localConversionImporter,
                    queueEngine = appContainer.queueEngine,
                    audioSettingsRepository = appContainer.audioSettingsRepository,
                    conversionPipeline = appContainer.audioConversionPipeline,
                )
            }
            LocalAudioScreen(
                viewModel = viewModel,
                onBack = navController::popBackStack,
                onOpenQueue = { navController.navigate(HomeMenuItem.QUEUE.route) },
            )
        }

        composable(HomeMenuItem.QUEUE.route) {
            val viewModel = rememberAppViewModel(container) { appContainer ->
                QueueViewModel(
                    queueRepository = appContainer.queueRepository,
                    queueEngine = appContainer.queueEngine,
                )
            }
            QueueScreen(viewModel = viewModel, onBack = navController::popBackStack)
        }

        composable(HomeMenuItem.DOWNLOADS.route) {
            val viewModel = rememberAppViewModel(container) { appContainer ->
                DownloadsViewModel(appContainer.downloadsRepository)
            }
            DownloadsScreen(viewModel = viewModel, onBack = navController::popBackStack)
        }

        composable(HomeMenuItem.AUDIO_SETTINGS.route) {
            val viewModel = rememberAppViewModel(container) { appContainer ->
                AudioSettingsViewModel(appContainer.audioSettingsRepository)
            }
            AudioSettingsScreen(viewModel = viewModel, onBack = navController::popBackStack)
        }

        composable(HomeMenuItem.SETTINGS.route) {
            SettingsScreen(
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                onBack = navController::popBackStack,
            )
        }
    }
}
