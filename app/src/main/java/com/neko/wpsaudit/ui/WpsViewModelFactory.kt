package com.neko.wpsaudit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.neko.wpsaudit.AppContainer

class WpsViewModelFactory(
    private val container: AppContainer,
    private val bssid: String? = null,
    private val auditId: Long? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(container) as T
            modelClass.isAssignableFrom(SetupViewModel::class.java) ->
                SetupViewModel(container, requireNotNull(bssid) { "bssid required" }) as T
            modelClass.isAssignableFrom(AuditViewModel::class.java) ->
                AuditViewModel(container, requireNotNull(auditId) { "auditId required" }) as T
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container) as T
            modelClass.isAssignableFrom(BruteForceViewModel::class.java) ->
                BruteForceViewModel(container, requireNotNull(bssid) { "bssid required" }) as T
            else -> error("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
