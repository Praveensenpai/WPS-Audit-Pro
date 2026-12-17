@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.neko.wpsaudit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.data.db.BruteForceAttemptEntity
import com.neko.wpsaudit.data.db.BruteForceSessionEntity
import com.neko.wpsaudit.data.repo.BruteForceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BruteForceViewModel(
    private val container: AppContainer,
    val bssid: String,
) : ViewModel() {
    private val repository = container.bruteForceRepository
    private val engine = container.engine

    val session: StateFlow<BruteForceSessionEntity?> = repository.observeSession(bssid)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Attempts auto-refresh whenever the session changes (progress updates, new attempts, etc.)
    val attempts: StateFlow<List<BruteForceAttemptEntity>> = combine(
        session,
        repository.observeSession(bssid),
    ) { _, _ -> Unit }
        .flatMapLatest { _ ->
            flow {
                emit(repository.getAttempts(bssid))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting.asStateFlow()

    fun start() {
        if (_starting.value) return
        _starting.value = true
        _message.value = null
        viewModelScope.launch {
            val ok = engine.startBruteForce(bssid)
            _starting.value = false
            if (!ok) {
                _message.value = "Unable to start brute force; another audit may already be running."
            }
        }
    }

    fun resume() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.markCooldownExpired(bssid, now)
        }
        start()
    }

    fun stop() {
        viewModelScope.launch {
            engine.stopBruteForce(bssid)
        }
    }

    fun deleteSession() {
        viewModelScope.launch {
            repository.deleteSessionAndAttempts(bssid)
        }
    }
}
