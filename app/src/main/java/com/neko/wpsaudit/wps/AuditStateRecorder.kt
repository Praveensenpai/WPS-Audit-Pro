package com.neko.wpsaudit.wps

import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.CandidateMethod
import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.LockoutKind
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.core.util.toCandidateStatus
import com.neko.wpsaudit.data.db.AppDatabase
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.CandidateEntity
import com.neko.wpsaudit.data.db.LockoutEventEntity
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.data.settings.UserSettings

enum class LoopDirective { CONTINUE, STOP }

/**
 * Persists attempt outcomes and orchestrates lockout/cooldown transitions.
 * All writes are durable so process death never loses an in-flight marker.
 */
class AuditStateRecorder(private val db: AppDatabase) {
    private val auditDao = db.auditDao()
    private val candidateDao = db.candidateDao()
    private val routerDao = db.routerDao()
    private val lockoutDao = db.lockoutDao()

    suspend fun applyOutcome(
        auditId: Long,
        candidate: CandidateEntity,
        router: RouterEntity,
        outcome: AttemptOutcome,
        countTimeouts: Boolean,
        now: Long = System.currentTimeMillis(),
    ): LoopDirective {
        val fresh = auditDao.getAudit(auditId) ?: return LoopDirective.STOP
        val method = methodName(candidate)
        return when {
            outcome.status == CandidateStatus.SUCCESS -> {
                candidateDao.update(candidate.asFinished(outcome, now))
                candidateDao.cancelPending(
                    auditId,
                    "Cancelled: audit already succeeded with another candidate. Not needed.",
                    now,
                )
                val counts = candidateCounts(auditId)
                auditDao.update(
                    fresh.copy(
                        state = AuditState.SUCCESS.name,
                        finishedAtMs = now,
                        currentCandidateId = null,
                        currentPin = null,
                        currentMethod = null,
                        currentLabel = null,
                        successPin = candidate.pin,
                        successMethod = candidate.method,
                        successLabel = candidate.label,
                        successAtMs = now,
                        stopReason = null,
                        stateExplanation = "Authorized audit succeeded at ${TimeFormat.formatDateTime(now)} using $method (${candidate.pin}). " +
                            outcome.explanation + " " +
                            if (outcome.passphrase != null) {
                                "The recovered passphrase is held in memory only unless explicitly exported."
                            } else {
                                "No parseable passphrase was recovered from this exchange."
                            },
                        totalCandidates = counts.total,
                        finishedCandidates = counts.finished,
                        consecutiveTimeouts = 0,
                    ),
                )
                LoopDirective.STOP
            }
            outcome.lockoutKind != null -> {
                candidateDao.update(candidate.asFinished(outcome, now))
                triggerLockout(
                    auditId = auditId,
                    kind = outcome.lockoutKind,
                    sourceCandidate = candidate,
                    detail = outcome.explanation,
                    now = now,
                )
                LoopDirective.STOP
            }
            outcome.status == CandidateStatus.UNSUPPORTED -> {
                candidateDao.update(candidate.asFinished(outcome, now))
                if (outcome.fatalUnsupported) {
                    candidateDao.cancelPending(
                        auditId,
                        "Cancelled: router reported WPS is unsupported; probing stopped.",
                        now,
                    )
                    val counts = candidateCounts(auditId)
                    auditDao.update(
                        fresh.copy(
                            state = AuditState.UNSUPPORTED.name,
                            finishedAtMs = now,
                            currentCandidateId = null,
                            currentPin = null,
                            currentMethod = null,
                            currentLabel = null,
                            stopReason = "WPS unsupported",
                            stateExplanation = outcome.explanation +
                                " Probing stopped immediately and pending candidates were cancelled.",
                            totalCandidates = counts.total,
                            finishedCandidates = counts.finished,
                            consecutiveTimeouts = 0,
                            lastErrorCode = outcome.configError,
                        ),
                    )
                    LoopDirective.STOP
                } else {
                    val counts = candidateCounts(auditId)
                    auditDao.update(
                        fresh.copy(
                            currentCandidateId = null,
                            currentPin = null,
                            currentMethod = null,
                            currentLabel = null,
                            consecutiveTimeouts = 0,
                            stateExplanation = outcome.explanation,
                            totalCandidates = counts.total,
                            finishedCandidates = counts.finished,
                        ),
                    )
                    LoopDirective.CONTINUE
                }
            }
            outcome.timedOut && countTimeouts -> {
                candidateDao.update(candidate.asFinished(outcome, now))
                val newTimeouts = fresh.consecutiveTimeouts + 1
                if (newTimeouts >= 3) {
                    triggerLockout(
                        auditId = auditId,
                        kind = LockoutKind.SUSPECTED_LOCKED,
                        sourceCandidate = candidate,
                        detail = outcome.explanation,
                        now = now,
                        forcedTimeouts = newTimeouts,
                    )
                    LoopDirective.STOP
                } else {
                    val counts = candidateCounts(auditId)
                    auditDao.update(
                        fresh.copy(
                            currentCandidateId = null,
                            currentPin = null,
                            currentMethod = null,
                            currentLabel = null,
                            consecutiveTimeouts = newTimeouts,
                            stateExplanation = "No WPS response on the last attempt (timeout $newTimeouts of 3). " +
                                "Continuing with the next pending candidate.",
                            totalCandidates = counts.total,
                            finishedCandidates = counts.finished,
                        ),
                    )
                    LoopDirective.CONTINUE
                }
            }
            else -> {
                candidateDao.update(candidate.asFinished(outcome, now))
                val counts = candidateCounts(auditId)
                val wasTimeout = outcome.timedOut
                val explanation = when {
                    wasTimeout -> "Attempt timed out without a verifiable response; candidate recorded UNVERIFIED_INTERRUPTED."
                    else -> outcome.explanation
                }
                auditDao.update(
                    fresh.copy(
                        currentCandidateId = null,
                        currentPin = null,
                        currentMethod = null,
                        currentLabel = null,
                        consecutiveTimeouts = 0,
                        stateExplanation = explanation,
                        totalCandidates = counts.total,
                        finishedCandidates = counts.finished,
                        lastErrorCode = outcome.configError,
                    ),
                )
                LoopDirective.CONTINUE
            }
        }
    }

    suspend fun triggerLockout(
        auditId: Long,
        kind: LockoutKind,
        sourceCandidate: CandidateEntity?,
        detail: String,
        now: Long,
        forcedTimeouts: Int? = null,
    ) {
        val audit = auditDao.getAudit(auditId) ?: return
        val router = routerDao.getRouter(audit.bssid) ?: return
        val cooldown = router.cooldownSeconds.coerceIn(
            UserSettings.MIN_COOLDOWN_SECONDS,
            UserSettings.MAX_COOLDOWN_SECONDS,
        )
        val until = now + cooldown * 1000L
        routerDao.setLockout(audit.bssid, kind.name, now, until, now)
        val explanation = when (kind) {
            LockoutKind.EXPLICIT -> {
                "Explicit WPS lockout detected at ${TimeFormat.formatDateTime(now)} (config_error=15). " +
                    "Probing stopped immediately. Per-router cooldown of $cooldown seconds is active until " +
                    "${TimeFormat.formatDateTime(until)}; resume requires cooldown expiry and explicit user approval."
            }
            LockoutKind.SUSPECTED_LOCKED -> {
                "Three consecutive no-response timeouts at ${TimeFormat.formatDateTime(now)}. " +
                    "Stopped as SUSPECTED_LOCKED (not confirmed lockout). Per-router cooldown of $cooldown seconds " +
                    "is active until ${TimeFormat.formatDateTime(until)}; resume requires cooldown expiry and explicit user approval."
            }
        }
        lockoutDao.insert(
            LockoutEventEntity(
                bssid = audit.bssid,
                auditId = auditId,
                kind = kind.name,
                detectedAtMs = now,
                cooldownSeconds = cooldown,
                cooldownUntilMs = until,
                sourcePin = sourceCandidate?.pin,
                sourceMethod = sourceCandidate?.method,
                explanation = "$detail $explanation",
            ),
        )
        val counts = candidateCounts(auditId)
        auditDao.update(
            audit.copy(
                state = AuditState.LOCKED.name,
                cooldownUntilMs = until,
                lockoutKind = kind.name,
                currentCandidateId = null,
                currentPin = null,
                currentMethod = null,
                currentLabel = null,
                finishedAtMs = null,
                stopReason = kind.name,
                stateExplanation = explanation,
                consecutiveTimeouts = forcedTimeouts ?: audit.consecutiveTimeouts,
                totalCandidates = counts.total,
                finishedCandidates = counts.finished,
                lastErrorCode = if (kind == LockoutKind.EXPLICIT) "15" else null,
            ),
        )
    }

    suspend fun finalizeExhausted(auditId: Long, now: Long = System.currentTimeMillis()) {
        val audit = auditDao.getAudit(auditId) ?: return
        if (audit.state.toAuditState() != AuditState.RUNNING) return
        val candidates = candidateDao.getCandidates(auditId)
        val counts = summarize(candidates)
        val anyNegative = candidates.any {
            val status = it.status.toCandidateStatus()
            status == CandidateStatus.FAILED ||
                status == CandidateStatus.FAILED_LOCKOUT ||
                status == CandidateStatus.UNVERIFIED_INTERRUPTED ||
                status == CandidateStatus.INTERRUPTED_UNKNOWN
        }
        val newState = if (!anyNegative && counts.unsupported > 0) AuditState.UNSUPPORTED else AuditState.FAILED
        val explanation = buildString {
            append("All candidates are complete; no working WPS PIN was found. ")
            append("Evaluated failures: ${counts.failed}. ")
            append("Unsupported/skipped as unsupported: ${counts.unsupported}. ")
            append("Unverified/interrupted: ${counts.unverified}. ")
            append("Known failures skipped without probing: ${counts.skippedKnown}. ")
            append("Cancelled: ${counts.cancelled}. ")
            append("No automatic retry is performed. Re-auditing requires a new authorized start, and known failed PINs remain excluded.")
        }
        auditDao.update(
            audit.copy(
                state = newState.name,
                finishedAtMs = now,
                currentCandidateId = null,
                currentPin = null,
                currentMethod = null,
                currentLabel = null,
                consecutiveTimeouts = 0,
                stopReason = if (newState == AuditState.UNSUPPORTED) "No supported method succeeded" else "Candidates exhausted",
                stateExplanation = explanation,
                totalCandidates = candidates.size,
                finishedCandidates = candidates.count { it.status.toCandidateStatus().isTerminal },
            ),
        )
    }

    suspend fun stopRunningAudit(auditId: Long, now: Long = System.currentTimeMillis()): AuditEntity? {
        val audit = auditDao.getAudit(auditId) ?: return null
        if (audit.state.toAuditState() != AuditState.RUNNING) return audit
        candidateDao.markInFlightUnverifiedInterrupted(
            auditId,
            "Stopped by user before outcome was confirmed. Marked UNVERIFIED_INTERRUPTED; excluded from automatic retry.",
            now,
        )
        candidateDao.cancelPending(
            auditId,
            "Cancelled: audit was stopped by user before this candidate was tried.",
            now,
        )
        val counts = candidateCounts(auditId)
        val updated = audit.copy(
            state = AuditState.STOPPED.name,
            finishedAtMs = now,
            currentCandidateId = null,
            currentPin = null,
            currentMethod = null,
            currentLabel = null,
            stopReason = "Stopped by user",
            stateExplanation = "Audit stopped by user at ${TimeFormat.formatDateTime(now)}. " +
                "The in-flight attempt, if any, was marked UNVERIFIED_INTERRUPTED and pending candidates were cancelled. " +
                "No silent retry occurs; known failures remain excluded.",
            totalCandidates = counts.total,
            finishedCandidates = counts.finished,
        )
        auditDao.update(updated)
        return updated
    }

    suspend fun interruptUnexpected(auditId: Long, errorMessage: String, now: Long = System.currentTimeMillis()) {
        val audit = auditDao.getAudit(auditId) ?: return
        if (audit.state.toAuditState() != AuditState.RUNNING) return
        candidateDao.markInFlightInterrupted(
            auditId,
            "Engine failed before outcome was confirmed: ${errorMessage.take(180)}. Marked INTERRUPTED_UNKNOWN; not retried automatically.",
            now,
        )
        val counts = candidateCounts(auditId)
        auditDao.update(
            audit.copy(
                state = AuditState.INTERRUPTED.name,
                finishedAtMs = now,
                currentCandidateId = null,
                currentPin = null,
                currentMethod = null,
                currentLabel = null,
                stopReason = "Engine error",
                stateExplanation = "The audit engine interrupted unexpectedly: ${errorMessage.take(180)}. " +
                    "The in-flight candidate was marked INTERRUPTED_UNKNOWN and is not retried automatically. " +
                    "Pending candidates remain available for explicit manual resume.",
                totalCandidates = counts.total,
                finishedCandidates = counts.finished,
            ),
        )
    }

    private fun CandidateEntity.asFinished(outcome: AttemptOutcome, now: Long): CandidateEntity = copy(
        status = outcome.status.name,
        explanation = outcome.explanation,
        finishedAtMs = now,
        wpsMessage = outcome.wpsMessage,
        configError = outcome.configError,
        wasPhysicalAttempt = true,
    )

    private fun methodName(candidate: CandidateEntity): String {
        val method = CandidateMethod.entries.firstOrNull { it.name == candidate.method }
        return method?.name?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() }
            ?: candidate.method
    }

    private suspend fun candidateCounts(auditId: Long): CandidateCounts {
        val candidates = candidateDao.getCandidates(auditId)
        val finished = candidates.count { it.status.toCandidateStatus().isTerminal }
        return CandidateCounts(total = candidates.size, finished = finished)
    }

    private data class CandidateCounts(
        val total: Int,
        val finished: Int,
    )

    private data class CandidateSummary(
        val failed: Int,
        val unsupported: Int,
        val unverified: Int,
        val skippedKnown: Int,
        val cancelled: Int,
    )

    private fun summarize(candidates: List<CandidateEntity>): CandidateSummary {
        val statuses = candidates.map { it.status.toCandidateStatus() }
        return CandidateSummary(
            failed = statuses.count { it == CandidateStatus.FAILED || it == CandidateStatus.FAILED_LOCKOUT },
            unsupported = statuses.count { it == CandidateStatus.UNSUPPORTED },
            unverified = statuses.count {
                it == CandidateStatus.UNVERIFIED_INTERRUPTED || it == CandidateStatus.INTERRUPTED_UNKNOWN
            },
            skippedKnown = statuses.count { it == CandidateStatus.SKIPPED_KNOWN_FAILURE },
            cancelled = statuses.count { it == CandidateStatus.CANCELLED },
        )
    }
}
