package com.neko.wpsaudit.data.repo

import androidx.room.withTransaction
import com.neko.wpsaudit.core.util.AuditPlanRequest
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.CandidatePlanner
import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.CandidateMethod
import com.neko.wpsaudit.core.util.PlannedCandidate
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.core.util.toCandidateStatus
import com.neko.wpsaudit.data.db.AppDatabase
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.AuditWithDetails
import com.neko.wpsaudit.data.db.CandidateEntity
import com.neko.wpsaudit.data.db.LockoutEventEntity
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.data.settings.SettingsRepository
import com.neko.wpsaudit.data.settings.UserSettings
import com.neko.wpsaudit.wps.ScannedNetwork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

sealed interface CreateAuditResult {
    data class Started(val auditId: Long) : CreateAuditResult
    data class Blocked(val existingAuditId: Long?, val message: String) : CreateAuditResult
}

sealed interface RequeueResult {
    data class Requeued(val candidate: CandidateEntity) : RequeueResult
    data class Rejected(val message: String) : RequeueResult
}

class AuditRepository(
    private val db: AppDatabase,
    private val settingsRepository: SettingsRepository,
) {
    private val routerDao = db.routerDao()
    private val auditDao = db.auditDao()
    private val candidateDao = db.candidateDao()
    private val lockoutDao = db.lockoutDao()

    fun observeRouters(): Flow<List<RouterEntity>> = routerDao.observeRouters()

    fun observeRouter(bssid: String): Flow<RouterEntity?> = routerDao.observeRouter(bssid)

    fun observeAllAudits(): Flow<List<AuditEntity>> = auditDao.observeAllAudits()

    fun observeAuditWithDetails(auditId: Long): Flow<AuditWithDetails?> = auditDao.observeAuditWithDetails(auditId)

    fun observeResumableAuditForRouter(bssid: String): Flow<AuditEntity?> = auditDao.observeResumableAuditForRouter(bssid)

    suspend fun getRouter(bssid: String): RouterEntity? = routerDao.getRouter(bssid)

    suspend fun getAudit(auditId: Long): AuditEntity? = auditDao.getAudit(auditId)

    suspend fun getAuditWithDetails(auditId: Long): AuditWithDetails? = auditDao.getAuditWithDetails(auditId)

    suspend fun getResumableAuditForRouter(bssid: String): AuditEntity? = auditDao.getResumableAuditForRouter(bssid)

    suspend fun getRunningAudits(): List<AuditEntity> = auditDao.getRunningAudits()

    suspend fun updateRouterCooldown(bssid: String, seconds: Int) {
        val safe = seconds.coerceIn(UserSettings.MIN_COOLDOWN_SECONDS, UserSettings.MAX_COOLDOWN_SECONDS)
        routerDao.updateCooldown(bssid, safe, System.currentTimeMillis())
    }

    suspend fun upsertScanResults(networks: List<ScannedNetwork>): Int {
        if (networks.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val defaultCooldown = settingsRepository.settings.first().defaultCooldownSeconds
        var touched = 0
        networks.forEach { network ->
            val existing = routerDao.getRouter(network.bssid)
            val router = RouterEntity(
                bssid = network.bssid.lowercase(),
                ssid = network.ssid,
                frequencyMhz = network.frequencyMhz,
                signalDbm = network.signalDbm,
                channel = network.channel,
                wpsSupported = network.wpsSupported,
                wpsVersion = network.wpsVersion,
                wpsState = network.wpsState,
                configMethods = network.configMethods,
                manufacturer = network.manufacturer,
                modelName = network.modelName,
                modelNumber = network.modelNumber,
                deviceName = network.deviceName,
                serialNumber = network.serialNumber,
                setupLocked = network.setupLocked,
                cooldownSeconds = existing?.cooldownSeconds ?: defaultCooldown,
                lockoutUntilMs = existing?.lockoutUntilMs,
                lockoutKind = existing?.lockoutKind,
                lockoutDetectedAtMs = existing?.lockoutDetectedAtMs,
                lastScannedAtMs = now,
                firstSeenAtMs = existing?.firstSeenAtMs ?: now,
                updatedAtMs = now,
            )
            routerDao.upsert(router)
            touched++
        }
        return touched
    }

    suspend fun buildPlan(
        router: RouterEntity,
        request: AuditPlanRequest,
        now: Long = System.currentTimeMillis(),
    ): List<PlannedCandidate> {
        val known = candidateDao.getKnownFailures(router.bssid)
        val successes = candidateDao.getSuccesses(router.bssid)
        return CandidatePlanner.buildPlan(router, request, known, successes, now)
    }

    suspend fun createAudit(
        routerBssid: String,
        request: AuditPlanRequest,
        attestationAccepted: Boolean,
        attestationStatement: String,
    ): CreateAuditResult {
        if (!attestationAccepted) {
            return CreateAuditResult.Blocked(null, "Authorization attestation is required before starting an audit.")
        }
        val now = System.currentTimeMillis()
        val router = routerDao.getRouter(routerBssid)
            ?: return CreateAuditResult.Blocked(null, "Router profile not found. Scan networks again before auditing.")
        if (!router.wpsSupported) {
            return CreateAuditResult.Blocked(null, "This network did not advertise WPS in its scan information; nothing was sent.")
        }
        auditDao.getResumableAuditForRouter(router.bssid)?.let { existing ->
            return CreateAuditResult.Blocked(
                existing.id,
                "An unfinished audit already exists for this router (${existing.state.toAuditState().name}). Open it instead of starting a duplicate test.",
            )
        }
        val lockoutUntil = router.lockoutUntilMs
        if (lockoutUntil != null && lockoutUntil > now) {
            return CreateAuditResult.Blocked(
                null,
                "Router cooldown is active until ${TimeFormat.formatShort(lockoutUntil)}. Probing stays stopped until it expires and you explicitly resume the existing audit.",
            )
        }
        auditDao.getRunningAudits().firstOrNull()?.let { running ->
            return CreateAuditResult.Blocked(
                running.id,
                "Another audit is already using the WPS engine on wlan0. Only one test sequence may run at a time; open the running audit.",
            )
        }

        val plan = buildPlan(router, request, now)
        if (plan.isEmpty()) {
            return CreateAuditResult.Blocked(null, "Select at least one candidate method or enter a valid manual PIN.")
        }
        if (plan.none { it.status == CandidateStatus.PENDING }) {
            return CreateAuditResult.Blocked(
                null,
                "No untried candidates remain: every selected PIN is already a known failure or unsupported. Known failures are never repeated automatically.",
            )
        }
        val methodsCsv = request.selectedMethodTokens()
        val auditId = db.withTransaction {
            val audit = AuditEntity(
                bssid = router.bssid,
                ssid = router.ssid,
                methodsCsv = methodsCsv,
                state = AuditState.RUNNING.name,
                attestationAccepted = true,
                attestationStatement = attestationStatement,
                attestationAtMs = now,
                createdAtMs = now,
                startedAtMs = now,
                totalCandidates = plan.size,
                finishedCandidates = plan.count { it.status.isTerminal },
                physicalAttempts = 0,
                consecutiveTimeouts = 0,
            )
            val newId = auditDao.insert(audit)
            val entities = plan.mapIndexed { index, planned ->
                CandidateEntity(
                    auditId = newId,
                    bssid = router.bssid,
                    orderIndex = index,
                    pin = planned.pin,
                    wirePin = planned.wirePin,
                    method = planned.method.name,
                    label = planned.label,
                    priority = planned.priority,
                    previouslySucceeded = planned.previouslySucceeded,
                    status = planned.status.name,
                    explanation = planned.explanation,
                    finishedAtMs = if (planned.status.isTerminal) now else null,
                    wasPhysicalAttempt = false,
                )
            }
            candidateDao.insertAll(entities)
            newId
        }
        return CreateAuditResult.Started(auditId)
    }

    suspend fun markCooldownExpiredIfNeeded(auditId: Long, now: Long = System.currentTimeMillis()): AuditEntity? {
        val audit = auditDao.getAudit(auditId) ?: return null
        if (audit.state == AuditState.LOCKED.name) {
            val until = audit.cooldownUntilMs
            if (until != null && until <= now) {
                val explanation = buildString {
                    append(audit.stateExplanation.orEmpty())
                    if (isNotEmpty()) append(" ")
                    append("Cooldown expired at ${TimeFormat.formatDateTime(until)}. No background probing occurred; resume requires explicit user approval.")
                }
                val updated = audit.copy(
                    state = AuditState.COOLDOWN_EXPIRED.name,
                    stateExplanation = explanation,
                )
                auditDao.update(updated)
                return updated
            }
        }
        return audit
    }

    suspend fun refreshExpiredCooldowns(now: Long = System.currentTimeMillis()) {
        auditDao.getExpiredLockedAudits(now).forEach { markCooldownExpiredIfNeeded(it.id, now) }
    }

    suspend fun requeueCandidate(
        auditId: Long,
        candidateId: Long,
        now: Long = System.currentTimeMillis(),
    ): RequeueResult {
        val audit = auditDao.getAudit(auditId)
            ?: return RequeueResult.Rejected("Audit not found.")
        val candidate = candidateDao.getCandidate(candidateId)
            ?: return RequeueResult.Rejected("Candidate not found.")
        if (candidate.auditId != auditId) {
            return RequeueResult.Rejected("Candidate does not belong to this audit.")
        }
        if (audit.state == AuditState.RUNNING.name) {
            return RequeueResult.Rejected("Audit is running. Stop it before requeueing a candidate.")
        }
        if (audit.state == AuditState.SUCCESS.name) {
            return RequeueResult.Rejected("Audit already succeeded; no retry is needed.")
        }
        if (audit.state == AuditState.LOCKED.name) {
            val until = audit.cooldownUntilMs ?: 0L
            if (until > now) {
                val remaining = TimeFormat.formatCountdown(until - now)
                return RequeueResult.Rejected("Router cooldown still active ($remaining remaining). Manual requeue is allowed only after it expires.")
            }
        }
        val router = routerDao.getRouter(audit.bssid)
        val routerUntil = router?.lockoutUntilMs
        if (routerUntil != null && routerUntil > now) {
            val remaining = TimeFormat.formatCountdown(routerUntil - now)
            return RequeueResult.Rejected("Router cooldown still active ($remaining remaining). Rerun is excluded until explicit expiry approval.")
        }
        val status = candidate.status.toCandidateStatus()
        if (status != CandidateStatus.INTERRUPTED_UNKNOWN && status != CandidateStatus.UNVERIFIED_INTERRUPTED) {
            return RequeueResult.Rejected("Only INTERRUPTED_UNKNOWN or UNVERIFIED_INTERRUPTED candidates can be requeued manually.")
        }
        if (status == CandidateStatus.UNVERIFIED_INTERRUPTED && audit.lockoutKind != null) {
            val until = audit.cooldownUntilMs
            if (until != null && until > now) {
                return RequeueResult.Rejected("Cooldown has not expired; unverified lockout candidates remain excluded.")
            }
        }
        val updatedCandidate = candidate.copy(
            status = CandidateStatus.PENDING.name,
            explanation = "Requeued manually by user at ${TimeFormat.formatDateTime(now)}; previous outcome ${candidate.status} required explicit approval.",
            startedAtMs = null,
            finishedAtMs = null,
            wpsMessage = null,
            configError = null,
        )
        db.withTransaction {
            candidateDao.update(updatedCandidate)
            val newFinished = (audit.finishedCandidates - 1).coerceAtLeast(0)
            auditDao.update(audit.copy(finishedCandidates = newFinished))
        }
        return RequeueResult.Requeued(updatedCandidate)
    }

    suspend fun stopInactiveAudit(auditId: Long, now: Long = System.currentTimeMillis()): AuditEntity? {
        val audit = auditDao.getAudit(auditId) ?: return null
        val state = audit.state.toAuditState()
        if (state != AuditState.LOCKED &&
            state != AuditState.COOLDOWN_EXPIRED &&
            state != AuditState.INTERRUPTED
        ) {
            return audit
        }
        return db.withTransaction {
            candidateDao.markInFlightInterrupted(
                auditId,
                "Audit stopped by user before outcome was confirmed. Marked INTERRUPTED_UNKNOWN; not retried automatically.",
                now,
            )
            candidateDao.cancelPending(
                auditId,
                "Cancelled: audit was stopped by user before this candidate was tried.",
                now,
            )
            val candidates = candidateDao.getCandidates(auditId)
            val finished = candidates.count { it.status.toCandidateStatus().isTerminal }
            val updated = audit.copy(
                state = AuditState.STOPPED.name,
                finishedAtMs = now,
                currentCandidateId = null,
                currentPin = null,
                currentMethod = null,
                currentLabel = null,
                stopReason = "Stopped by user",
                stateExplanation = "Audit stopped by user at ${TimeFormat.formatDateTime(now)}. In-flight work, if any, was marked UNVERIFIED_INTERRUPTED; pending candidates were cancelled and are not retried automatically. Known failures remain excluded.",
                finishedCandidates = finished,
            )
            auditDao.update(updated)
            updated
        }
    }

    suspend fun insertLockoutEvent(event: LockoutEventEntity): Long = lockoutDao.insert(event)

    suspend fun clearAllData() {
        db.withTransaction {
            candidateDao.deleteAll()
            lockoutDao.deleteAll()
            auditDao.deleteAll()
            routerDao.deleteAll()
        }
    }
}
