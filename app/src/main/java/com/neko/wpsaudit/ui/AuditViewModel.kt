@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.neko.wpsaudit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.AuditWithDetails
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.reports.ExportFormat
import com.neko.wpsaudit.wps.EngineActionResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AuditViewModel(
    private val container: AppContainer,
    private val auditId: Long,
) : ViewModel() {
    private val repository = container.repository

    val details: StateFlow<AuditWithDetails?> = repository.observeAuditWithDetails(auditId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val router: StateFlow<RouterEntity?> = details
        .flatMapLatest { d -> if (d == null) flowOf(null) else repository.observeRouter(d.audit.bssid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val liveLogs: StateFlow<List<String>> = container.engine.liveLogs
        .map { it[auditId].orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val passphrase: StateFlow<String?> = container.engine.passphrases
        .map { it[auditId] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    val nowMs: StateFlow<Long> = _nowMs.asStateFlow()

    private val _actionInProgress = MutableStateFlow(false)
    val actionInProgress: StateFlow<Boolean> = _actionInProgress.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _exportInProgress = MutableStateFlow(false)
    val exportInProgress: StateFlow<Boolean> = _exportInProgress.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _nowMs.value = now
                val audit = repository.getAudit(auditId)
                if (audit != null && audit.state == "LOCKED" &&
                    audit.cooldownUntilMs != null && audit.cooldownUntilMs <= now
                ) {
                    repository.markCooldownExpiredIfNeeded(auditId, now)
                }
                delay(500)
            }
        }
    }

    fun stopAudit() {
        if (_actionInProgress.value) return
        _actionInProgress.value = true
        viewModelScope.launch {
            container.engine.stopAudit(auditId)
            _actionInProgress.value = false
            _message.value = "Audit stopped. In-flight work was not retried automatically."
        }
    }

    fun resumeAudit() {
        if (_actionInProgress.value) return
        _actionInProgress.value = true
        viewModelScope.launch {
            when (val result = container.engine.resumeAudit(auditId)) {
                is EngineActionResult.Accepted -> _message.value = "Resuming audit explicitly. Wi-Fi will be used by the WPS engine."
                is EngineActionResult.Rejected -> _message.value = result.message
            }
            _actionInProgress.value = false
        }
    }

    fun requeueAndResume(candidateId: Long) {
        if (_actionInProgress.value) return
        _actionInProgress.value = true
        viewModelScope.launch {
            when (val result = container.engine.requeueAndResume(auditId, candidateId)) {
                is EngineActionResult.Accepted -> _message.value = "Candidate requeued explicitly and audit resumed."
                is EngineActionResult.Rejected -> _message.value = result.message
            }
            _actionInProgress.value = false
        }
    }

    fun exportReport(format: ExportFormat, includePassphrase: Boolean) {
        if (_exportInProgress.value) return
        _exportInProgress.value = true
        viewModelScope.launch {
            try {
                val detailsNow = repository.getAuditWithDetails(auditId)
                if (detailsNow == null) {
                    _message.value = "Audit record unavailable for export."
                    return@launch
                }
                val routerNow = repository.getRouter(detailsNow.audit.bssid)
                val pass = container.engine.passphraseFor(auditId)
                if (includePassphrase && pass == null) {
                    _message.value = "Passphrase is unavailable in memory after restart; export without it or rerun the test."
                    return@launch
                }
                val result = container.exporter.export(
                    details = detailsNow,
                    router = routerNow,
                    format = format,
                    includePassphrase = includePassphrase && pass != null,
                    passphrase = pass,
                )
                container.exporter.share(result)
                _message.value = "Exported ${result.file.name}"
            } catch (e: Exception) {
                _message.value = "Report export failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _exportInProgress.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
