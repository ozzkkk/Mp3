package com.ozzkkk.mp3topluindirici.ui.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ozzkkk.mp3topluindirici.data.repository.AppPreferencesRepository
import com.ozzkkk.mp3topluindirici.domain.model.AppThemeMode
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: AppPreferencesRepository,
) : ViewModel() {
    val themeMode: StateFlow<AppThemeMode> = repository.observeThemeMode()

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }
}
