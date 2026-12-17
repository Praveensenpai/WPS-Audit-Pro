package com.neko.wpsaudit.data.repo

import androidx.room.withTransaction
import com.neko.wpsaudit.core.util.BruteForceSessionStatus
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.data.db.AppDatabase
import com.neko.wpsaudit.data.db.BruteForceAttemptEntity
import com.neko.wpsaudit.data.db.BruteForceSessionEntity
import com.neko.wpsaudit.core.util.BruteForceAttemptStatus
import kotlinx.coroutines.flow.Flow

class BruteForceRepository(private val db: AppDatabase) {
    private val sessionDao = db.bruteForceSessionDao()
    private val attemptDao = db.bruteForceAttemptDao()

    fun observeSession(bssid: String): Flow<BruteForceSessionEntity?> =
        sessionDao.observeSession(bssid)

    suspend fun getSession(bssid: String): BruteForceSessionEntity? =
        sessionDao.getSession(bssid)

    suspend fun getAllSessions(): List<BruteForceSessionEntity> =
        sessionDao.getAllSessions()

    suspend fun getRunningSessions(): List<BruteForceSessionEntity> =
        sessionDao.getRunningSessions()

    /**
     * Creates or resets a brute force session for a BSSID.
     * Initializes all 11,000 PIN attempts as UNTESTED.
     */
    suspend fun createSession(
        bssid: String,
        ssid: String,
        totalPinCount: Int,
        now: Long = System.currentTimeMillis(),
    ): BruteForceSessionEntity {
        val session = BruteForceSessionEntity(
            bssid = bssid,
            ssid = ssid,
            status = BruteForceSessionStatus.IDLE.name,
            currentPinIndex = 0,
            pinsAttempted = 0,
            pinsSucceeded = 0,
            pinsFailed = 0,
            successPin = null,
            successMethod = null,
            successAtMs = null,
            cooldownUntilMs = null,
            lockoutKind = null,
            lockoutDetectedAtMs = null,
            createdAtMs = now,
            startedAtMs = null,
            finishedAtMs = null,
            updatedAtMs = now,
        )
        db.withTransaction {
            sessionDao.upsert(session)
            // Insert all attempts as UNTESTED
            val attempts = (0 until totalPinCount).map { index ->
                BruteForceAttemptEntity(
                    bssid = bssid,
                    sequenceIndex = index,
                    pin = "", // PIN resolved at attempt time from dataset loader
                    status = BruteForceAttemptStatus.UNTESTED.name,
                    attemptedAtMs = null,
                    configError = null,
                    wasPhysicalAttempt = false,
                )
            }
            attemptDao.insertAll(attempts)
        }
        return session
    }

    /**
     * Starts a brute force session. Returns false if already running.
     */
    suspend fun startSession(bssid: String, now: Long = System.currentTimeMillis()): Boolean {
        val session = sessionDao.getSession(bssid) ?: return false
        if (session.status == BruteForceSessionStatus.RUNNING.name) return false
        if (session.status == BruteForceSessionStatus.SUCCESS.name) return false
        return sessionDao.updateStatus(bssid, BruteForceSessionStatus.RUNNING.name, now) > 0
    }

    /**
     * Records that a PIN attempt is in progress (TESTED status).
     */
    suspend fun markAttemptInProgress(
        bssid: String,
        sequenceIndex: Int,
        pin: String,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return attemptDao.markAttempted(bssid, sequenceIndex, pin, now)
    }

    /**
     * Records a failed attempt.
     */
    suspend fun recordFailure(
        bssid: String,
        sequenceIndex: Int,
        configError: String?,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return attemptDao.markFailed(bssid, sequenceIndex, now, configError)
    }

    /**
     * Records a failed attempt due to lockout.
     */
    suspend fun recordFailureLockout(
        bssid: String,
        sequenceIndex: Int,
        configError: String?,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return attemptDao.markFailedLockout(bssid, sequenceIndex, now, configError)
    }

    /**
     * Records a successful attempt.
     */
    suspend fun recordSuccess(
        bssid: String,
        sequenceIndex: Int,
        pin: String,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return attemptDao.markSucceeded(bssid, sequenceIndex, now)
    }

    /**
     * Advances session progress counters.
     */
    suspend fun updateProgress(
        bssid: String,
        currentPinIndex: Int,
        pinsAttempted: Int,
        pinsSucceeded: Int,
        pinsFailed: Int,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return sessionDao.updateProgress(bssid, currentPinIndex, pinsAttempted, pinsSucceeded, pinsFailed, now)
    }

    /**
     * Records lockout on the session and router.
     */
    suspend fun recordLockout(
        bssid: String,
        ssid: String,
        cooldownUntilMs: Long,
        lockoutKind: String,
        detectedAtMs: Long,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return sessionDao.recordLockout(bssid, cooldownUntilMs, lockoutKind, detectedAtMs, now)
    }

    /**
     * Marks cooldown as expired for a session.
     */
    suspend fun markCooldownExpired(bssid: String, now: Long): Int {
        return sessionDao.markCooldownExpired(bssid, now)
    }

    /**
     * Marks a running session as interrupted (crash recovery).
     */
    suspend fun markRunningAsInterrupted(bssid: String, now: Long): Int {
        return sessionDao.markRunningAsInterrupted(bssid, now)
    }

    /**
     * Marks the in-flight attempt as interrupted unknown.
     */
    suspend fun markInFlightInterrupted(
        bssid: String,
        sequenceIndex: Int,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return attemptDao.markInFlightInterrupted(bssid, sequenceIndex, now)
    }

    /**
     * Records session success with the exact PIN.
     */
    suspend fun recordSessionSuccess(
        bssid: String,
        pin: String,
        method: String,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return sessionDao.recordSuccess(bssid, pin, method, now, now)
    }

    /**
     * Stops a session (user-initiated).
     */
    suspend fun stopSession(
        bssid: String,
        now: Long = System.currentTimeMillis(),
    ): Int {
        return sessionDao.updateStatus(bssid, BruteForceSessionStatus.STOPPED.name, now)
    }

    /**
     * Deletes all brute force data for a BSSID (dataset replacement/deletion).
     */
    suspend fun deleteSessionAndAttempts(bssid: String) {
        db.withTransaction {
            attemptDao.deleteAttempts(bssid)
            sessionDao.deleteSession(bssid)
        }
    }

    suspend fun getAttempts(bssid: String): List<BruteForceAttemptEntity> {
        return attemptDao.getAttempts(bssid)
    }

    suspend fun getAttempt(bssid: String, sequenceIndex: Int): BruteForceAttemptEntity? {
        return attemptDao.getAttempt(bssid, sequenceIndex)
    }

    suspend fun getFirstSuccess(bssid: String): BruteForceAttemptEntity? {
        return attemptDao.getFirstSuccess(bssid)
    }

    suspend fun countFailed(bssid: String): Int = attemptDao.countFailed(bssid)
    suspend fun countSucceeded(bssid: String): Int = attemptDao.countSucceeded(bssid)
    suspend fun countUntested(bssid: String): Int = attemptDao.countUntested(bssid)

    suspend fun clearAllData() {
        db.withTransaction {
            attemptDao.deleteAll()
            sessionDao.deleteAll()
        }
    }
}
