@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.neko.wpsaudit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.core.util.AuditPlanRequest
import com.neko.wpsaudit.core.util.PinDatasetLoader
import com.neko.wpsaudit.core.util.PinUtils
import com.neko.wpsaudit.core.util.PlannedCandidate
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.data.settings.UserSettings
import com.neko.wpsaudit.data.repo.BruteForceRepository
import com.neko.wpsaudit.data.repo.CreateAuditResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SetupFormState(
    val manualPin: String = "",
    val includeCurated: Boolean = true,
    val includeDerived: Boolean = true,
    val importedText: String = "",
    val includeNullPin: Boolean = true,
    val includePixieDust: Boolean = false,
    val includePbc: Boolean = false,
    val includeBruteForce: Boolean = false,
    val attestationAccepted: Boolean = false,
) {
    val manualPinInvalid: Boolean
        get() = manualPin.isNotBlank() && !PinUtils.isValidPin(manualPin)

    val importedResult: PinUtils.ImportedParseResult
        get() = PinUtils.parseImportedPins(importedText)

    val bruteForceEnabled: Boolean
        get() = includeBruteForce

    fun toRequest(): AuditPlanRequest = AuditPlanRequest(
        manualPin = manualPin.takeIf { PinUtils.isValidPin(it) },
        includeCuratedDefaults = includeCurated,
        includeBssidDerived = includeDerived,
        importedPins = importedResult.pins,
        includeNullPin = includeNullPin,
        includePixieDust = includePixieDust,
        includePbc = includePbc,
        includeBruteForce = includeBruteForce,
    )
}

class SetupViewModel(
    private val container: AppContainer,
    val bssid: String,
) : ViewModel() {
    private val repository = container.repository
    private val bruteForceRepository = container.bruteForceRepository

    val router: StateFlow<RouterEntity?> = repository.observeRouter(bssid)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val resumableAudit: StateFlow<AuditEntity?> = repository.observeResumableAuditForRouter(bssid)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<UserSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _form = MutableStateFlow(SetupFormState())
    val form: StateFlow<SetupFormState> = _form.asStateFlow()

    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    val nowMs: StateFlow<Long> = _nowMs.asStateFlow()

    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val plan: StateFlow<List<PlannedCandidate>> = combine(router, form) { r, f -> r to f }
        .mapLatest { (r, f) ->
            if (r == null) emptyList() else repository.buildPlan(r, f.toRequest())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _nowMs.value = now
                repository.refreshExpiredCooldowns(now)
                val resumable = repository.getResumableAuditForRouter(bssid)
                if (resumable != null && resumable.state == "LOCKED" &&
                    resumable.cooldownUntilMs != null && now >= resumable.cooldownUntilMs
                ) {
                    repository.markCooldownExpiredIfNeeded(resumable.id, now)
                }
                delay(1_000)
            }
        }
    }

    fun setManualPin(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(8)
        _form.value = _form.value.copy(manualPin = digits)
    }

    fun setIncludeCurated(value: Boolean) = updateForm { it.copy(includeCurated = value) }

    fun setIncludeDerived(value: Boolean) = updateForm { it.copy(includeDerived = value) }

    fun setImportedText(value: String) = updateForm { it.copy(importedText = value) }

    fun setIncludeNullPin(value: Boolean) = updateForm { it.copy(includeNullPin = value) }

    fun setIncludePixieDust(value: Boolean) = updateForm { it.copy(includePixieDust = value) }

    fun setIncludePbc(value: Boolean) = updateForm { it.copy(includePbc = value) }

    fun setIncludeBruteForce(value: Boolean) = updateForm { it.copy(includeBruteForce = value) }

    fun setAttestationAccepted(value: Boolean) = updateForm { it.copy(attestationAccepted = value) }

    private fun updateForm(transform: (SetupFormState) -> SetupFormState) {
        _form.value = transform(_form.value)
        _message.value = null
    }

    fun updateRouterCooldown(seconds: Int) {
        viewModelScope.launch {
            repository.updateRouterCooldown(bssid, seconds)
            _message.value = "Router cooldown saved as $seconds seconds."
        }
    }

    fun startAudit(
        onStarted: (Long) -> Unit,
        onStartBruteForce: (String) -> Unit,
    ) {
        if (_starting.value) return
        val currentRouter = router.value
        if (currentRouter == null) {
            _message.value = "Router details unavailable. Scan again before auditing."
            return
        }
        val currentForm = _form.value

        if (currentForm.includeBruteForce) {
            _starting.value = true
            _message.value = null
            viewModelScope.launch {
                val totalPinCount = PinDatasetLoader.totalPinCount(container.context)
                bruteForceRepository.createSession(
                    bssid = currentRouter.bssid,
                    ssid = currentRouter.ssid,
                    totalPinCount = totalPinCount,
                )
                _starting.value = false
                if (container.engine.startBruteForce(currentRouter.bssid)) {
                    onStartBruteForce(currentRouter.bssid)
                } else {
                    _message.value = "Another audit is already using the WPS engine. Open that audit instead."
                }
            }
            return
        }

        if (currentForm.manualPinInvalid) {
            _message.value = "Enter a valid 8-digit WPS PIN with a valid checksum, or leave the manual PIN blank."
            return
        }
        _starting.value = true
        _message.value = null
        viewModelScope.launch {
            val result = repository.createAudit(
                routerBssid = currentRouter.bssid,
                request = currentForm.toRequest(),
                attestationAccepted = currentForm.attestationAccepted,
                attestationStatement = ATTESTATION_STATEMENT,
            )
            _starting.value = false
            when (result) {
                is CreateAuditResult.Blocked -> _message.value = result.message
                is CreateAuditResult.Started -> {
                    if (container.engine.startAudit(result.auditId)) {
                        onStarted(result.auditId)
                    } else {
                        container.engine.stopAudit(result.auditId)
                        _message.value = "Another audit is already using the WPS engine. Open that audit instead."
                    }
                }
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    companion object {
        const val ATTESTATION_STATEMENT =
            "I own this network or have explicit permission to test it for authorized WPS security auditing."
    }
}
