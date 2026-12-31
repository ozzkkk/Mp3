package com.ozzkkk.mp3topluindirici

import com.ozzkkk.mp3topluindirici.data.repository.InMemoryAppPreferencesRepository
import com.ozzkkk.mp3topluindirici.data.repository.InMemoryAudioSettingsRepository
import com.ozzkkk.mp3topluindirici.domain.model.AppThemeMode
import com.ozzkkk.mp3topluindirici.domain.model.AudioFormat
import com.ozzkkk.mp3topluindirici.domain.model.AudioQuality
import com.ozzkkk.mp3topluindirici.ui.feature.AudioSettingsViewModel
import com.ozzkkk.mp3topluindirici.ui.feature.SettingsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `ses ayarları güncellenir`() = runTest {
        val repository = InMemoryAudioSettingsRepository()
        val vm = AudioSettingsViewModel(repository)

        vm.setFormat(AudioFormat.OGG)
        vm.setQuality(AudioQuality.LOW)
        vm.setNormalize(false)
        vm.setOverwrite(true)
        advanceUntilIdle()

        val settings = vm.settings.first()
        assertEquals(AudioFormat.OGG, settings.outputFormat)
        assertEquals(AudioQuality.LOW, settings.quality)
        assertFalse(settings.normalizeVolume)
        assertTrue(settings.overwriteExisting)
    }

    @Test
    fun `tema tercihi güncellenir`() = runTest {
        val repository = InMemoryAppPreferencesRepository()
        val vm = SettingsViewModel(repository)

        assertEquals(AppThemeMode.SYSTEM, vm.themeMode.first())

        vm.setThemeMode(AppThemeMode.DARK)
        advanceUntilIdle()

        assertEquals(AppThemeMode.DARK, vm.themeMode.first())
    }
}
