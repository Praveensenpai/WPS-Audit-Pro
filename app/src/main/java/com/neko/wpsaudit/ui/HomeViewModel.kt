package com.neko.wpsaudit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.data.settings.UserSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    val routers: StateFlow<List<RouterEntity>> = repository.observeRouters()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val audits: StateFlow<List<AuditEntity>> = repository.observeAllAudits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<UserSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    private val _scanInfo = MutableStateFlow<String?>(null)
    val scanInfo: StateFlow<String?> = _scanInfo.asStateFlow()

    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    val nowMs: StateFlow<Long> = _nowMs.asStateFlow()

    init {
        viewModelScope.launch {
            container.engine.awaitRecovery()
            repository.refreshExpiredCooldowns()
            scanNetworks()
        }
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _nowMs.value = now
                repository.refreshExpiredCooldowns(now)
                delay(1_000)
            }
        }
    }

    fun scanNetworks() {
        if (_scanning.value) return
        _scanning.value = true
        _scanError.value = null
        _scanInfo.value = null
        viewModelScope.launch {
            val outcome = container.engine.scanNetworks()
            _scanning.value = false
            if (outcome.success) {
                _scanInfo.value = "Scanned ${outcome.count} network${if (outcome.count == 1) "" else "s"} via root iw."
            } else {
                _scanError.value = outcome.error ?: "Scan failed."
            }
        }
    }

    fun clearScanInfo() {
        _scanInfo.value = null
    }
}
