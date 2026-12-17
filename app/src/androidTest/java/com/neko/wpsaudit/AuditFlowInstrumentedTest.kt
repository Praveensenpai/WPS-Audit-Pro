package com.neko.wpsaudit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.neko.wpsaudit.core.util.AuditPlanRequest
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.CandidateMethod
import com.neko.wpsaudit.core.util.CandidatePlanner
import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.BruteForceAttemptStatus
import com.neko.wpsaudit.core.util.BruteForceSessionStatus
import com.neko.wpsaudit.core.util.LockoutKind
import com.neko.wpsaudit.data.db.AppDatabase
import com.neko.wpsaudit.data.db.BruteForceAttemptEntity
import com.neko.wpsaudit.data.db.BruteForceSessionEntity
import com.neko.wpsaudit.data.repo.AuditRepository
import com.neko.wpsaudit.data.repo.BruteForceRepository
import com.neko.wpsaudit.data.repo.CreateAuditResult
import com.neko.wpsaudit.data.repo.RequeueResult
import com.neko.wpsaudit.data.settings.SettingsRepository
import com.neko.wpsaudit.wps.AttemptOutcome
import com.neko.wpsaudit.wps.AuditStateRecorder
import com.neko.wpsaudit.wps.LoopDirective
import com.neko.wpsaudit.wps.ScannedNetwork
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuditFlowInstrumentedTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: AuditRepository
    private lateinit var bruteForceRepository: BruteForceRepository
    private lateinit var recorder: AuditStateRecorder

    private val bssid = "b4:86:18:7f:65:a3"
    private val otherBssid = "12:34:56:78:9a:bc"
    private val thirdBssid = "00:1d:7e:12:34:56"

    private fun network(
        bssid: String = this.bssid,
        ssid: String = "Excitel_Prashant_2.4",
        wpsSupported: Boolean = true,
        configMethods: String? = "Display, PBC, Keypad",
    ) = ScannedNetwork(
        bssid = bssid,
        ssid = ssid,
        frequencyMhz = 2437,
        signalDbm = -36,
        channel = 6,
        wpsSupported = wpsSupported,
        wpsVersion = "1.0",
        wpsState = "2 (Configured)",
        configMethods = configMethods,
        manufacturer = "Realtek Semiconductor Corp.",
        modelName = "RTL8671",
        modelNumber = "EV-2010-09-20",
        deviceName = "EARTH-2022",
        serialNumber = "123456789012347",
        setupLocked = false,
    )

    private suspend fun upsertRouter(bssid: String = this.bssid, wpsSupported: Boolean = true) {
        repository.upsertScanResults(listOf(network(bssid = bssid, wpsSupported = wpsSupported)))
        repository.updateRouterCooldown(bssid, 300)
    }

    private suspend fun startAudit(
        request: AuditPlanRequest,
        routerBssid: String = bssid,
        statement: String = "I own this router and am authorized to run this WPS audit.",
    ): Long {
        val result = repository.createAudit(routerBssid, request, true, statement)
        assertTrue("Expected Started but was $result", result is CreateAuditResult.Started)
        return (result as CreateAuditResult.Started).auditId
    }

    private suspend fun router(bssid: String = this.bssid) = requireNotNull(db.routerDao().getRouter(bssid))

    private suspend fun audit(auditId: Long) = requireNotNull(db.auditDao().getAudit(auditId))

    private suspend fun candidate(candidateId: Long) =
        requireNotNull(db.candidateDao().getCandidate(candidateId))

    private suspend fun markInFlight(auditId: Long, candidateId: Long, now: Long) {
        val audit = audit(auditId)
        val candidate = candidate(candidateId)
        db.candidateDao().update(
            candidate.copy(
                status = CandidateStatus.IN_FLIGHT.name,
                startedAtMs = now,
                finishedAtMs = null,
                explanation = null,
            ),
        )
        db.auditDao().update(
            audit.copy(
                currentCandidateId = candidate.id,
                currentPin = candidate.pin,
                currentMethod = candidate.method,
                currentLabel = candidate.label,
                physicalAttempts = audit.physicalAttempts + 1,
            ),
        )
    }

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AuditRepository(db, SettingsRepository(context))
        bruteForceRepository = BruteForceRepository(db)
        recorder = AuditStateRecorder(db)
        upsertRouter()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun failedPinPersistsAndIsSkippedInLaterAudits() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "83490910",
            includeCuratedDefaults = false,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val candidates = db.candidateDao().getCandidates(auditId)
        assertEquals(1, candidates.size)
        assertEquals("83490910", candidates.single().pin)

        val now = 10_000L
        markInFlight(auditId, candidates.single().id, now)
        val directive = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(candidates.single().id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.FAILED,
                explanation = "Router rejected the PIN (WPS msg=8, config_error=18).",
                wpsMessage = "8",
                configError = "18",
            ),
            countTimeouts = true,
            now = now + 500,
        )
        assertEquals(LoopDirective.CONTINUE, directive)

        val failed = candidate(candidates.single().id)
        assertEquals(CandidateStatus.FAILED.name, failed.status)
        assertEquals(now + 500, failed.finishedAtMs)
        assertTrue(failed.wasPhysicalAttempt)
        assertTrue(failed.explanation!!.contains("rejected the PIN"))
        assertEquals(AuditState.RUNNING.name, audit(auditId).state)

        recorder.finalizeExhausted(auditId, now + 1_000)
        val finishedAudit = audit(auditId)
        assertEquals(AuditState.FAILED.name, finishedAudit.state)
        assertEquals(now + 1_000, finishedAudit.finishedAtMs)
        assertTrue(finishedAudit.stateExplanation!!.contains("No automatic retry"))
        assertTrue(finishedAudit.stateExplanation!!.contains("Known failures skipped"))
        assertNotNull(db.candidateDao().findKnownFailurePin(bssid, "83490910"))

        val blocked = repository.createAudit(bssid, request, true, "Owned router")
        assertTrue(blocked is CreateAuditResult.Blocked)
        assertTrue((blocked as CreateAuditResult.Blocked).message.contains("No untried candidates remain"))

        val mixedRequest = AuditPlanRequest(
            manualPin = "83490910",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val plan = repository.buildPlan(router(), mixedRequest, now + 2_000)
        val skipped = plan.first { it.pin == "83490910" }
        assertEquals(CandidateStatus.SKIPPED_KNOWN_FAILURE, skipped.status)
        assertTrue(skipped.explanation!!.contains("already failed on this router"))
        assertTrue(skipped.explanation!!.contains("never repeated automatically"))

        val secondAuditId = startAudit(mixedRequest)
        val secondCandidates = db.candidateDao().getCandidates(secondAuditId)
        val skippedEntity = secondCandidates.first { it.pin == "83490910" }
        assertEquals(CandidateStatus.SKIPPED_KNOWN_FAILURE.name, skippedEntity.status)
        assertFalse(skippedEntity.wasPhysicalAttempt)
        assertNull(skippedEntity.startedAtMs)
        assertEquals(20, secondCandidates.count { it.status == CandidateStatus.PENDING.name })
        assertEquals(1, audit(secondAuditId).finishedCandidates)
    }

    @Test
    fun failedLockoutCandidateIsKnownFailureAndNotRequeueable() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "83490910",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val first = db.candidateDao().getCandidates(auditId).first { it.pin == "83490910" }
        val now = 50_000L
        markInFlight(auditId, first.id, now)
        val directive = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(first.id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.FAILED_LOCKOUT,
                explanation = "PIN rejected first, then router reported lockout; never retried automatically.",
                wpsMessage = "8",
                configError = "15",
                lockoutKind = LockoutKind.EXPLICIT,
            ),
            countTimeouts = true,
            now = now + 100,
        )
        assertEquals(LoopDirective.STOP, directive)
        val lockedCandidate = candidate(first.id)
        assertEquals(CandidateStatus.FAILED_LOCKOUT.name, lockedCandidate.status)
        assertEquals(AuditState.LOCKED.name, audit(auditId).state)
        assertEquals(LockoutKind.EXPLICIT.name, audit(auditId).lockoutKind)
        assertNotNull(db.candidateDao().findKnownFailurePin(bssid, "83490910"))

        // Even after cooldown expiry, a confirmed FAILED_LOCKOUT candidate is never requeued.
        val until = requireNotNull(audit(auditId).cooldownUntilMs)
        val expired = requireNotNull(repository.markCooldownExpiredIfNeeded(auditId, until))
        assertEquals(AuditState.COOLDOWN_EXPIRED.name, expired.state)
        val rejected = repository.requeueCandidate(auditId, first.id, until)
        assertTrue(rejected is RequeueResult.Rejected)
        assertTrue((rejected as RequeueResult.Rejected).message.contains("Only INTERRUPTED_UNKNOWN"))
        assertEquals(CandidateStatus.FAILED_LOCKOUT.name, candidate(first.id).status)
    }

    @Test
    fun explicitLockoutRequiresCooldownExpiryAndExplicitRequeue() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val candidates = db.candidateDao().getCandidates(auditId)
        assertEquals(20, candidates.size)

        val now = 1_000_000L
        markInFlight(auditId, candidates[0].id, now)
        val directive = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(candidates[0].id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.UNVERIFIED_INTERRUPTED,
                explanation = "Router reported WPS lockout before this PIN could be verified; it is excluded from automatic retry until explicitly requeued.",
                configError = "15",
                lockoutKind = LockoutKind.EXPLICIT,
            ),
            countTimeouts = true,
            now = now + 100,
        )
        assertEquals(LoopDirective.STOP, directive)

        val lockedCandidate = candidate(candidates[0].id)
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED.name, lockedCandidate.status)
        assertTrue(lockedCandidate.explanation!!.contains("before this PIN could be verified"))

        val until = now + 100 + 300_000L
        val lockedAudit = audit(auditId)
        assertEquals(AuditState.LOCKED.name, lockedAudit.state)
        assertEquals(LockoutKind.EXPLICIT.name, lockedAudit.lockoutKind)
        assertEquals(until, lockedAudit.cooldownUntilMs)
        assertNull(lockedAudit.finishedAtMs)
        assertTrue(lockedAudit.stateExplanation!!.contains("Probing stopped immediately"))
        assertEquals(19, candidates.drop(1).count { candidate(it.id).status == CandidateStatus.PENDING.name })

        val lockedRouter = router()
        assertEquals(LockoutKind.EXPLICIT.name, lockedRouter.lockoutKind)
        assertEquals(until, lockedRouter.lockoutUntilMs)
        val details = requireNotNull(db.auditDao().getAuditWithDetails(auditId))
        assertEquals(1, details.lockoutEvents.size)
        val event = details.lockoutEvents.single()
        assertEquals(LockoutKind.EXPLICIT.name, event.kind)
        assertEquals("12345670", event.sourcePin)
        assertEquals(CandidateMethod.MANUAL_PIN.name, event.sourceMethod)
        assertEquals(until, event.cooldownUntilMs)

        // Duplicate tests are blocked; the unfinished audit must be resumed instead.
        val blocked = repository.createAudit(
            bssid,
            AuditPlanRequest(
                manualPin = "83490910",
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
            ),
            true,
            "Owned router",
        )
        assertTrue(blocked is CreateAuditResult.Blocked)
        val blockedResult = blocked as CreateAuditResult.Blocked
        assertEquals(auditId, blockedResult.existingAuditId)
        assertTrue(blockedResult.message.contains("unfinished audit"))

        val earlyRequeue = repository.requeueCandidate(auditId, candidates[0].id, until - 1)
        assertTrue(earlyRequeue is RequeueResult.Rejected)
        assertTrue((earlyRequeue as RequeueResult.Rejected).message.contains("cooldown still active"))
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED.name, candidate(candidates[0].id).status)

        val beforeExpiry = requireNotNull(repository.markCooldownExpiredIfNeeded(auditId, until - 1))
        assertEquals(AuditState.LOCKED.name, beforeExpiry.state)
        val expired = requireNotNull(repository.markCooldownExpiredIfNeeded(auditId, until))
        assertEquals(AuditState.COOLDOWN_EXPIRED.name, expired.state)
        assertTrue(expired.stateExplanation!!.contains("Cooldown expired at"))
        assertTrue(expired.stateExplanation!!.contains("resume requires explicit user approval"))

        val requeued = repository.requeueCandidate(auditId, candidates[0].id, until)
        assertTrue(requeued is RequeueResult.Requeued)
        val reset = candidate(candidates[0].id)
        assertEquals(CandidateStatus.PENDING.name, reset.status)
        assertNull(reset.finishedAtMs)
        assertNull(reset.startedAtMs)
        assertTrue(reset.explanation!!.contains("Requeued manually by user"))
        val afterRequeue = audit(auditId)
        assertEquals(AuditState.COOLDOWN_EXPIRED.name, afterRequeue.state)
        assertEquals(20, afterRequeue.totalCandidates)
        assertEquals(0, afterRequeue.finishedCandidates)

        // Stopping the now-inactive expired audit retains lockout history on router and audit.
        val stopped = requireNotNull(repository.stopInactiveAudit(auditId, until + 1_000))
        assertEquals(AuditState.STOPPED.name, stopped.state)
        assertTrue(candidates.all { candidate(it.id).status == CandidateStatus.CANCELLED.name })
        assertEquals(1, requireNotNull(db.auditDao().getAuditWithDetails(auditId)).lockoutEvents.size)
        assertEquals(until, router().lockoutUntilMs)
        assertEquals(LockoutKind.EXPLICIT.name, router().lockoutKind)
    }

    @Test
    fun threeConsecutiveTimeoutsTriggerSuspectedLockedWithConfiguredCooldown() = runBlocking {
        repository.updateRouterCooldown(bssid, 45)
        assertEquals(45, router().cooldownSeconds)

        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val candidates = db.candidateDao().getCandidates(auditId)
        val base = 5_000_000L
        for (index in 0..1) {
            val at = base + index * 1_000L
            markInFlight(auditId, candidates[index].id, at)
            val directive = recorder.applyOutcome(
                auditId = auditId,
                candidate = candidate(candidates[index].id),
                router = router(),
                outcome = AttemptOutcome(
                    status = CandidateStatus.UNVERIFIED_INTERRUPTED,
                    explanation = "No WPS response within the attempt timeout window.",
                    timedOut = true,
                ),
                countTimeouts = true,
                now = at + 500,
            )
            assertEquals(LoopDirective.CONTINUE, directive)
            val currentAudit = audit(auditId)
            assertEquals(AuditState.RUNNING.name, currentAudit.state)
            assertEquals(index + 1, currentAudit.consecutiveTimeouts)
            assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED.name, candidate(candidates[index].id).status)
        }

        val thirdAt = base + 2_000L
        markInFlight(auditId, candidates[2].id, thirdAt)
        val stopDirective = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(candidates[2].id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.UNVERIFIED_INTERRUPTED,
                explanation = "No WPS response within the attempt timeout window.",
                timedOut = true,
            ),
            countTimeouts = true,
            now = thirdAt + 500,
        )
        assertEquals(LoopDirective.STOP, stopDirective)
        val lockedAudit = audit(auditId)
        assertEquals(AuditState.LOCKED.name, lockedAudit.state)
        assertEquals(LockoutKind.SUSPECTED_LOCKED.name, lockedAudit.lockoutKind)
        assertEquals(3, lockedAudit.consecutiveTimeouts)
        assertEquals(thirdAt + 500 + 45_000L, lockedAudit.cooldownUntilMs)
        assertTrue(lockedAudit.stateExplanation!!.contains("Three consecutive no-response timeouts"))
        assertTrue(lockedAudit.stateExplanation!!.contains("Stopped as SUSPECTED_LOCKED"))

        val lockedRouter = router()
        assertEquals(LockoutKind.SUSPECTED_LOCKED.name, lockedRouter.lockoutKind)
        assertEquals(lockedAudit.cooldownUntilMs, lockedRouter.lockoutUntilMs)
        val details = requireNotNull(db.auditDao().getAuditWithDetails(auditId))
        val event = details.lockoutEvents.single()
        assertEquals(LockoutKind.SUSPECTED_LOCKED.name, event.kind)
        assertEquals(45, event.cooldownSeconds)
        assertEquals(candidates[2].pin, event.sourcePin)
        assertEquals(lockedAudit.cooldownUntilMs, event.cooldownUntilMs)
        assertTrue(candidates.drop(3).all { candidate(it.id).status == CandidateStatus.PENDING.name })
    }

    @Test
    fun timeoutThatShouldNotCountResetsOrPreservesCounterAndUnsupportedContinues() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = false,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val first = db.candidateDao().getCandidates(auditId).single()
        markInFlight(auditId, first.id, 100L)
        val directive = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(first.id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.UNVERIFIED_INTERRUPTED,
                explanation = "Timeout without a response.",
                timedOut = true,
            ),
            countTimeouts = false,
            now = 200L,
        )
        assertEquals(LoopDirective.CONTINUE, directive)
        val after = audit(auditId)
        assertEquals(AuditState.RUNNING.name, after.state)
        assertEquals(0, after.consecutiveTimeouts)
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED.name, candidate(first.id).status)

        // A non-fatal unsupported outcome (e.g. PBC timeout) continues without
        // incrementing the consecutive-timeout lockout counter.
        val secondId = db.auditDao().getAudit(auditId)!!.let { _ ->
            db.candidateDao().insert(
                candidate(first.id).copy(
                    id = 0,
                    orderIndex = 1,
                    pin = CandidatePlanner.PBC_DISPLAY,
                    wirePin = null,
                    method = CandidateMethod.PBC.name,
                    label = "Push button (PBC)",
                    priority = CandidateMethod.PBC.sortPriority,
                    status = CandidateStatus.IN_FLIGHT.name,
                    startedAtMs = 300L,
                    finishedAtMs = null,
                ),
            )
        }
        val secondDirective = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(secondId),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.UNSUPPORTED,
                explanation = "PBC window timed out after 60 seconds without a confirmed credential.",
            ),
            countTimeouts = true,
            now = 400L,
        )
        assertEquals(LoopDirective.CONTINUE, secondDirective)
        val afterPbc = audit(auditId)
        assertEquals(AuditState.RUNNING.name, afterPbc.state)
        assertEquals(0, afterPbc.consecutiveTimeouts)
        assertEquals(CandidateStatus.UNSUPPORTED.name, candidate(secondId).status)
    }

    @Test
    fun successStopsCancelsPendingStoresPinAndPrioritizesFutureAudit() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val candidates = db.candidateDao().getCandidates(auditId)
        val now = 7_000_000L
        markInFlight(auditId, candidates[0].id, now)
        val directive = recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(candidates[0].id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.SUCCESS,
                explanation = "WPS credentials were received and the Network Key was parsed from the supplicant log.",
                passphrase = "Chan@12#34",
                wpsMessage = "0",
                configError = "0",
            ),
            countTimeouts = true,
            now = now + 500,
        )
        assertEquals(LoopDirective.STOP, directive)
        val successAudit = audit(auditId)
        assertEquals(AuditState.SUCCESS.name, successAudit.state)
        assertEquals("12345670", successAudit.successPin)
        assertEquals(CandidateMethod.MANUAL_PIN.name, successAudit.successMethod)
        assertEquals(now + 500, successAudit.successAtMs)
        assertEquals(now + 500, successAudit.finishedAtMs)
        assertNull(successAudit.cooldownUntilMs)
        assertTrue(successAudit.stateExplanation!!.contains("Network Key was parsed"))
        assertTrue(successAudit.stateExplanation!!.contains("in memory only unless explicitly exported"))
        assertEquals(CandidateStatus.SUCCESS.name, candidate(candidates[0].id).status)

        val cancelled = candidates.drop(1).map { candidate(it.id) }
        assertTrue(cancelled.all { it.status == CandidateStatus.CANCELLED.name })
        assertTrue(cancelled.all { it.explanation!!.contains("audit already succeeded") })

        val details = requireNotNull(db.auditDao().getAuditWithDetails(auditId))
        assertFalse(details.toString().contains("Chan@12#34"))
        assertFalse(details.candidates.toString().contains("Chan@12#34"))
        assertEquals(listOf("12345670"), db.candidateDao().getSuccesses(bssid).map { it.pin })

        val secondRequest = AuditPlanRequest(
            manualPin = "83490910",
            includeCuratedDefaults = false,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val secondAuditId = startAudit(secondRequest)
        val planned = db.candidateDao().getCandidates(secondAuditId)
        assertEquals(2, planned.size)
        assertEquals("12345670", planned[0].pin)
        assertEquals(0, planned[0].orderIndex)
        assertTrue(planned[0].previouslySucceeded)
        assertEquals(CandidateStatus.PENDING.name, planned[0].status)
        assertEquals("83490910", planned[1].pin)
        assertFalse(planned[1].previouslySucceeded)
    }

    @Test
    fun successWithoutParseablePassphraseDoesNotClaimKeyWasParsed() = runBlocking {
        val auditId = startAudit(
            AuditPlanRequest(
                manualPin = "12345670",
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
            ),
        )
        val only = db.candidateDao().getCandidates(auditId).single()
        markInFlight(auditId, only.id, 1_000L)
        recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(only.id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.SUCCESS,
                explanation = "Router reported WPS success (msg=11, config_error=0).",
                passphrase = null,
                wpsMessage = "11",
                configError = "0",
            ),
            countTimeouts = true,
            now = 2_000L,
        )
        val explanation = audit(auditId).stateExplanation!!
        assertTrue(explanation.contains("Router reported WPS success"))
        assertTrue(explanation.contains("No parseable passphrase was recovered"))
        assertFalse(explanation.contains("Network Key was parsed"))
        assertEquals("12345670", audit(auditId).successPin)
    }

    @Test
    fun crashInterruptedCandidateBecomesInterruptedUnknownAndCanBeRequeued() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val candidates = db.candidateDao().getCandidates(auditId)
        markInFlight(auditId, candidates[0].id, 1_000L)
        recorder.interruptUnexpected(auditId, "simulated process death", 2_000L)

        val interrupted = audit(auditId)
        assertEquals(AuditState.INTERRUPTED.name, interrupted.state)
        assertEquals(2_000L, interrupted.finishedAtMs)
        assertNull(interrupted.currentCandidateId)
        assertTrue(interrupted.stateExplanation!!.contains("INTERRUPTED_UNKNOWN"))
        assertTrue(interrupted.stateExplanation!!.contains("not retried automatically"))

        val unknown = candidate(candidates[0].id)
        assertEquals(CandidateStatus.INTERRUPTED_UNKNOWN.name, unknown.status)
        assertTrue(unknown.explanation!!.contains("not retried automatically"))
        assertEquals(2_000L, unknown.finishedAtMs)
        assertEquals(19, candidates.drop(1).count { candidate(it.id).status == CandidateStatus.PENDING.name })

        val rejectedPending = repository.requeueCandidate(auditId, candidates[1].id, 3_000L)
        assertTrue(rejectedPending is RequeueResult.Rejected)
        assertTrue((rejectedPending as RequeueResult.Rejected).message.contains("Only INTERRUPTED_UNKNOWN"))

        val requeue = repository.requeueCandidate(auditId, candidates[0].id, 3_000L)
        assertTrue(requeue is RequeueResult.Requeued)
        val reset = candidate(candidates[0].id)
        assertEquals(CandidateStatus.PENDING.name, reset.status)
        assertNull(reset.finishedAtMs)
        assertNull(reset.startedAtMs)
        assertTrue(reset.explanation!!.contains("Requeued manually by user"))

        // Pending candidate is now visible for an explicit manual resume, and
        // stopping the inactive interrupted audit cancels it without probing.
        val stopped = requireNotNull(repository.stopInactiveAudit(auditId, 4_000L))
        assertEquals(AuditState.STOPPED.name, stopped.state)
        assertTrue(candidates.all { candidate(it.id).status == CandidateStatus.CANCELLED.name })
    }

    @Test
    fun stopRunningAuditMarksInFlightUnverifiedAndCancelsPending() = runBlocking {
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val auditId = startAudit(request)
        val candidates = db.candidateDao().getCandidates(auditId)
        markInFlight(auditId, candidates[0].id, 10_000L)
        val stopped = requireNotNull(recorder.stopRunningAudit(auditId, 11_000L))
        assertEquals(AuditState.STOPPED.name, stopped.state)
        assertEquals(11_000L, stopped.finishedAtMs)
        assertNull(stopped.currentCandidateId)
        assertTrue(stopped.stateExplanation!!.contains("UNVERIFIED_INTERRUPTED"))
        assertEquals(20, stopped.totalCandidates)
        assertEquals(20, stopped.finishedCandidates)
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED.name, candidate(candidates[0].id).status)
        assertTrue(candidates.drop(1).all { candidate(it.id).status == CandidateStatus.CANCELLED.name })

        // Only the unverified in-flight candidate may be requeued; cancelled
        // pending candidates remain excluded.
        val rejected = repository.requeueCandidate(auditId, candidates[1].id, 12_000L)
        assertTrue(rejected is RequeueResult.Rejected)
        val requeued = repository.requeueCandidate(auditId, candidates[0].id, 12_000L)
        assertTrue(requeued is RequeueResult.Requeued)
        assertEquals(CandidateStatus.PENDING.name, candidate(candidates[0].id).status)
        assertEquals(19, audit(auditId).finishedCandidates)
    }

    @Test
    fun stopInactiveAuditCannotOverwriteSuccess() = runBlocking {
        val auditId = startAudit(
            AuditPlanRequest(
                manualPin = "12345670",
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
            ),
        )
        val only = db.candidateDao().getCandidates(auditId).single()
        markInFlight(auditId, only.id, 1_000L)
        recorder.applyOutcome(
            auditId = auditId,
            candidate = candidate(only.id),
            router = router(),
            outcome = AttemptOutcome(
                status = CandidateStatus.SUCCESS,
                explanation = "WPS credentials were received and the Network Key was parsed from the supplicant log.",
                passphrase = "Chan@12#34",
            ),
            countTimeouts = true,
            now = 2_000L,
        )
        val guarded = requireNotNull(repository.stopInactiveAudit(auditId, 3_000L))
        assertEquals(AuditState.SUCCESS.name, guarded.state)
        assertEquals("12345670", guarded.successPin)
        assertEquals(CandidateStatus.SUCCESS.name, candidate(only.id).status)
    }

    @Test
    fun createAuditGuardsAttestationSupportSelectionDuplicatesAndRunningEngine() = runBlocking {
        val manualOnly = AuditPlanRequest(
            manualPin = "31957199",
            includeCuratedDefaults = false,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val noAttestation = repository.createAudit(bssid, manualOnly, false, "none")
        assertTrue(noAttestation is CreateAuditResult.Blocked)
        assertTrue((noAttestation as CreateAuditResult.Blocked).message.contains("Authorization attestation is required"))

        upsertRouter(otherBssid, wpsSupported = false)
        val unsupported = repository.createAudit(otherBssid, manualOnly, true, "Owned router")
        assertTrue(unsupported is CreateAuditResult.Blocked)
        assertTrue((unsupported as CreateAuditResult.Blocked).message.contains("did not advertise WPS"))

        upsertRouter(thirdBssid, wpsSupported = true)
        val noCandidates = repository.createAudit(
            thirdBssid,
            AuditPlanRequest(
                manualPin = "12345678", // invalid checksum
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
            ),
            true,
            "Owned router",
        )
        assertTrue(noCandidates is CreateAuditResult.Blocked)
        assertTrue((noCandidates as CreateAuditResult.Blocked).message.contains("Select at least one candidate"))

        val started = repository.createAudit(bssid, manualOnly, true, "Owned router")
        assertTrue(started is CreateAuditResult.Started)
        val auditId = (started as CreateAuditResult.Started).auditId

        val duplicate = repository.createAudit(bssid, manualOnly, true, "Owned router")
        assertTrue(duplicate is CreateAuditResult.Blocked)
        val duplicateBlocked = duplicate as CreateAuditResult.Blocked
        assertEquals(auditId, duplicateBlocked.existingAuditId)
        assertTrue(duplicateBlocked.message.contains("An unfinished audit already exists"))

        val parallel = repository.createAudit(thirdBssid, manualOnly, true, "Owned router")
        assertTrue(parallel is CreateAuditResult.Blocked)
        val parallelBlocked = parallel as CreateAuditResult.Blocked
        assertEquals(auditId, parallelBlocked.existingAuditId)
        assertTrue(parallelBlocked.message.contains("Another audit is already using the WPS engine"))
    }

    @Test
    fun routerCooldownSettingIsClampedAndEditable() = runBlocking {
        repository.updateRouterCooldown(bssid, 5)
        assertEquals(30, router().cooldownSeconds)
        repository.updateRouterCooldown(bssid, 99_999)
        assertEquals(7_200, router().cooldownSeconds)
        repository.updateRouterCooldown(bssid, 123)
        assertEquals(123, router().cooldownSeconds)
    }

    // ── Brute force session tests ──
    @Test
    fun bruteForceSessionCreatesWithAllPinsUntested() = runBlocking {
        val now = 1_000L
        val session = bruteForceRepository.createSession(bssid, "Excitel_Prashant_2.4", 100, now)

        assertEquals(bssid, session.bssid)
        assertEquals("Excitel_Prashant_2.4", session.ssid)
        assertEquals(BruteForceSessionStatus.IDLE.name, session.status)
        assertEquals(0, session.currentPinIndex)
        assertEquals(0, session.pinsAttempted)
        assertEquals(0, session.pinsSucceeded)
        assertEquals(0, session.pinsFailed)
        assertNull(session.successPin)
        assertEquals(now, session.createdAtMs)

        // All 100 attempts should be UNTESTED
        val attempts = bruteForceRepository.getAttempts(bssid)
        assertEquals(100, attempts.size)
        assertTrue(attempts.all { it.status == BruteForceAttemptStatus.UNTESTED.name })
        assertEquals(0, attempts.count { it.status == BruteForceAttemptStatus.TESTED.name })
        assertEquals(0, attempts.count { it.status == BruteForceAttemptStatus.FAILED.name })
        assertEquals(0, attempts.count { it.status == BruteForceAttemptStatus.SUCCESS.name })
    }

    @Test
    fun bruteForceSessionIsPerBssidIsolated() = runBlocking {
        val now = 1_000L
        upsertRouter(bssid)
        upsertRouter(otherBssid)
        bruteForceRepository.createSession(bssid, "Router-1", 10, now)
        bruteForceRepository.createSession(otherBssid, "Router-2", 20, now)

        val attemptsA = bruteForceRepository.getAttempts(bssid)
        val attemptsB = bruteForceRepository.getAttempts(otherBssid)
        assertEquals(10, attemptsA.size)
        assertEquals(20, attemptsB.size)

        val sessions = bruteForceRepository.getAllSessions()
        assertEquals(2, sessions.size)
        assertTrue(sessions.any { it.bssid == bssid })
        assertTrue(sessions.any { it.bssid == otherBssid })
    }

    @Test
    fun bruteForceAttemptProgressUpdates() = runBlocking {
        val now = 1_000L
        bruteForceRepository.createSession(bssid, "TestRouter", 100, now)

        // Mark a few attempts as tested/failed
        bruteForceRepository.markAttemptInProgress(bssid, 0, "12345670", now)
        bruteForceRepository.recordFailure(bssid, 0, "config_error=18", now + 100)
        bruteForceRepository.updateProgress(bssid, 1, 1, 0, 1, now + 100)

        bruteForceRepository.markAttemptInProgress(bssid, 1, "00000000", now + 200)
        bruteForceRepository.recordFailure(bssid, 1, null, now + 300)
        bruteForceRepository.updateProgress(bssid, 2, 2, 0, 2, now + 300)

        val session = bruteForceRepository.getSession(bssid)!!
        assertEquals(2, session.currentPinIndex)
        assertEquals(2, session.pinsAttempted)
        assertEquals(0, session.pinsSucceeded)
        assertEquals(2, session.pinsFailed)

        val attempts = bruteForceRepository.getAttempts(bssid)
        assertEquals(2, attempts.count { it.status == BruteForceAttemptStatus.FAILED.name })
        assertEquals(98, attempts.count { it.status == BruteForceAttemptStatus.UNTESTED.name })
    }

    @Test
    fun bruteForceRecordsSuccessWithExactPin() = runBlocking {
        val now = 1_000L
        bruteForceRepository.createSession(bssid, "TestRouter", 100, now)

        // Verify session exists with null successPin initially
        val initial = bruteForceRepository.getSession(bssid)!!
        assertNull(initial.successPin)

        bruteForceRepository.markAttemptInProgress(bssid, 5, "83490910", now + 500)
        bruteForceRepository.recordSuccess(bssid, 5, "83490910", now + 600)
        bruteForceRepository.updateProgress(bssid, 6, 6, 1, 0, now + 600)
        val rows = bruteForceRepository.recordSessionSuccess(bssid, "83490910", "BRUTE_FORCE", now + 600)
        assertEquals(1, rows)

        val session = bruteForceRepository.getSession(bssid)!!
        assertEquals(BruteForceSessionStatus.SUCCESS.name, session.status)
        assertEquals("BRUTE_FORCE", session.successMethod)
        assertEquals(now + 600, session.successAtMs)

        // successPin is stored on the session and the attempt record
        val successAttempt = bruteForceRepository.getFirstSuccess(bssid)
        assertNotNull(successAttempt)
        assertEquals(5, successAttempt!!.sequenceIndex)
        assertEquals("83490910", successAttempt.pin)
        assertEquals(BruteForceAttemptStatus.SUCCESS.name, successAttempt.status)
    }

    @Test
    fun bruteForceRecordsLockoutAndStops() = runBlocking {
        val now = 1_000L
        val cooldownUntil = now + 300_000L // 5 minutes
        bruteForceRepository.createSession(bssid, "TestRouter", 100, now)

        bruteForceRepository.markAttemptInProgress(bssid, 10, "12345670", now + 500)
        bruteForceRepository.recordFailureLockout(bssid, 10, "config_error=15", now + 600)
        bruteForceRepository.recordLockout(
            bssid = bssid,
            ssid = "TestRouter",
            cooldownUntilMs = cooldownUntil,
            lockoutKind = "EXPLICIT",
            detectedAtMs = now + 600,
            now = now + 600,
        )

        val session = bruteForceRepository.getSession(bssid)!!
        assertEquals(BruteForceSessionStatus.LOCKED.name, session.status)
        assertEquals(cooldownUntil, session.cooldownUntilMs)
        assertEquals("EXPLICIT", session.lockoutKind)

        val lockoutAttempt = bruteForceRepository.getAttempt(bssid, 10)
        assertEquals(BruteForceAttemptStatus.FAILED_LOCKOUT.name, lockoutAttempt!!.status)
        assertEquals("config_error=15", lockoutAttempt.configError)
    }

    @Test
    fun bruteForceStopUpdatesProgressAndMarksStopped() = runBlocking {
        val now = 1_000L
        bruteForceRepository.createSession(bssid, "TestRouter", 100, now)

        // Simulate some progress
        bruteForceRepository.updateProgress(bssid, 25, 25, 1, 24, now + 5000)

        val rows = bruteForceRepository.stopSession(bssid, now + 6000)
        assertEquals(1, rows)

        val session = bruteForceRepository.getSession(bssid)!!
        assertEquals(BruteForceSessionStatus.STOPPED.name, session.status)
        assertEquals(now + 6000, session.finishedAtMs)
        assertEquals(25, session.currentPinIndex)
        assertEquals(25, session.pinsAttempted)
    }

    @Test
    fun bruteForceDeleteSessionRemovesAllData() = runBlocking {
        val now = 1_000L
        bruteForceRepository.createSession(bssid, "TestRouter", 10, now)
        bruteForceRepository.markAttemptInProgress(bssid, 0, "12345670", now + 100)
        bruteForceRepository.recordFailure(bssid, 0, null, now + 200)

        bruteForceRepository.deleteSessionAndAttempts(bssid)

        assertNull(bruteForceRepository.getSession(bssid))
        assertTrue(bruteForceRepository.getAttempts(bssid).isEmpty())
        assertEquals(0, bruteForceRepository.countUntested(bssid))
        assertEquals(0, bruteForceRepository.countFailed(bssid))
        assertEquals(0, bruteForceRepository.countSucceeded(bssid))
    }

    @Test
    fun bruteForceRunningSessionsDetected() = runBlocking {
        val now = 1_000L
        upsertRouter(bssid)
        upsertRouter(otherBssid)
        bruteForceRepository.createSession(bssid, "Router-1", 10, now)
        bruteForceRepository.createSession(otherBssid, "Router-2", 10, now)

        // Mark one as RUNNING
        db.bruteForceSessionDao().updateStatus(bssid, BruteForceSessionStatus.RUNNING.name, now)

        val running = bruteForceRepository.getRunningSessions()
        assertEquals(1, running.size)
        assertEquals(bssid, running.single().bssid)
    }
}
