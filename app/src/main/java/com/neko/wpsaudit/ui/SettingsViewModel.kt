package com.neko.wpsaudit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.core.util.ThemeMode
import com.neko.wpsaudit.data.settings.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<UserSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _resetting = MutableStateFlow(false)
    val resetting: StateFlow<Boolean> = _resetting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun setDefaultCooldown(seconds: Int) {
        viewModelScope.launch {
            container.settingsRepository.setDefaultCooldown(seconds)
            _message.value = "Default cooldown for newly scanned routers saved as ${seconds.coerceIn(UserSettings.MIN_COOLDOWN_SECONDS, UserSettings.MAX_COOLDOWN_SECONDS)} seconds."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.settingsRepository.setThemeMode(mode)
        }
    }

    fun resetAllData() {
        if (_resetting.value) return
        _resetting.value = true
        viewModelScope.launch {
            container.engine.resetAllData()
            container.exporter.clearAllReports()
            _resetting.value = false
            _message.value = "All audit data and cached reports were deleted."
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
