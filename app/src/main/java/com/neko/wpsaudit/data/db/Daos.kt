package com.neko.wpsaudit.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RouterDao {
    @Query("SELECT * FROM routers ORDER BY wpsSupported DESC, signalDbm DESC, ssid COLLATE NOCASE ASC")
    fun observeRouters(): Flow<List<RouterEntity>>

    @Query("SELECT * FROM routers WHERE bssid = :bssid")
    fun observeRouter(bssid: String): Flow<RouterEntity?>

    @Query("SELECT * FROM routers WHERE bssid = :bssid")
    suspend fun getRouter(bssid: String): RouterEntity?

    @Upsert
    suspend fun upsert(router: RouterEntity)

    @Query("UPDATE routers SET cooldownSeconds = :seconds, updatedAtMs = :now WHERE bssid = :bssid")
    suspend fun updateCooldown(bssid: String, seconds: Int, now: Long)

    @Query(
        "UPDATE routers SET lockoutUntilMs = :untilMs, lockoutKind = :kind, " +
            "lockoutDetectedAtMs = :detectedAtMs, updatedAtMs = :now WHERE bssid = :bssid",
    )
    suspend fun setLockout(bssid: String, kind: String, detectedAtMs: Long, untilMs: Long, now: Long)

    @Query(
        "UPDATE routers SET lockoutUntilMs = NULL, lockoutKind = NULL, " +
            "lockoutDetectedAtMs = NULL, updatedAtMs = :now WHERE bssid = :bssid",
    )
    suspend fun clearLockout(bssid: String, now: Long)

    @Query("DELETE FROM routers")
    suspend fun deleteAll()
}

@Dao
interface AuditDao {
    @Insert
    suspend fun insert(audit: AuditEntity): Long

    @Update
    suspend fun update(audit: AuditEntity)

    @Query("SELECT * FROM audits WHERE id = :id")
    suspend fun getAudit(id: Long): AuditEntity?

    @Query("SELECT * FROM audits WHERE id = :id")
    fun observeAudit(id: Long): Flow<AuditEntity?>

    @Transaction
    @Query("SELECT * FROM audits WHERE id = :id")
    fun observeAuditWithDetails(id: Long): Flow<AuditWithDetails?>

    @Transaction
    @Query("SELECT * FROM audits WHERE id = :id")
    suspend fun getAuditWithDetails(id: Long): AuditWithDetails?

    @Query("SELECT * FROM audits ORDER BY createdAtMs DESC")
    fun observeAllAudits(): Flow<List<AuditEntity>>

    @Query("SELECT * FROM audits ORDER BY createdAtMs DESC")
    suspend fun getAllAudits(): List<AuditEntity>

    @Query(
        "SELECT * FROM audits WHERE bssid = :bssid AND state IN ('RUNNING','LOCKED','COOLDOWN_EXPIRED','INTERRUPTED') " +
            "ORDER BY createdAtMs DESC LIMIT 1",
    )
    suspend fun getResumableAuditForRouter(bssid: String): AuditEntity?

    @Query(
        "SELECT * FROM audits WHERE bssid = :bssid AND state IN ('RUNNING','LOCKED','COOLDOWN_EXPIRED','INTERRUPTED') " +
            "ORDER BY createdAtMs DESC LIMIT 1",
    )
    fun observeResumableAuditForRouter(bssid: String): Flow<AuditEntity?>

    @Query("SELECT * FROM audits WHERE state = 'RUNNING' ORDER BY createdAtMs ASC")
    suspend fun getRunningAudits(): List<AuditEntity>

    @Query("SELECT * FROM audits WHERE state = 'LOCKED' AND cooldownUntilMs IS NOT NULL AND cooldownUntilMs <= :now")
    suspend fun getExpiredLockedAudits(now: Long): List<AuditEntity>

    @Query("UPDATE audits SET state = :state, stateExplanation = :explanation, finishedAtMs = :finishedAt WHERE id = :id AND state = 'LOCKED'")
    suspend fun markCooldownExpired(id: Long, state: String, explanation: String, finishedAt: Long?): Int

    @Query("DELETE FROM audits")
    suspend fun deleteAll()
}

@Dao
interface CandidateDao {
    @Insert
    suspend fun insertAll(candidates: List<CandidateEntity>): List<Long>

    @Insert
    suspend fun insert(candidate: CandidateEntity): Long

    @Update
    suspend fun update(candidate: CandidateEntity)

    @Query("SELECT * FROM audit_candidates WHERE id = :id")
    suspend fun getCandidate(id: Long): CandidateEntity?

    @Query("SELECT * FROM audit_candidates WHERE auditId = :auditId ORDER BY orderIndex ASC, id ASC")
    suspend fun getCandidates(auditId: Long): List<CandidateEntity>

    @Query("SELECT * FROM audit_candidates WHERE auditId = :auditId ORDER BY orderIndex ASC, id ASC")
    fun observeCandidates(auditId: Long): Flow<List<CandidateEntity>>

    @Query(
        "SELECT * FROM audit_candidates WHERE bssid = :bssid AND status IN ('FAILED','FAILED_LOCKOUT') " +
            "ORDER BY finishedAtMs DESC",
    )
    suspend fun getKnownFailures(bssid: String): List<CandidateEntity>

    @Query("SELECT * FROM audit_candidates WHERE bssid = :bssid AND status = 'SUCCESS' ORDER BY finishedAtMs DESC")
    suspend fun getSuccesses(bssid: String): List<CandidateEntity>

    @Query(
        "SELECT * FROM audit_candidates WHERE bssid = :bssid AND pin = :pin " +
            "AND status IN ('FAILED','FAILED_LOCKOUT') ORDER BY finishedAtMs DESC LIMIT 1",
    )
    suspend fun findKnownFailurePin(bssid: String, pin: String): CandidateEntity?

    @Query(
        "UPDATE audit_candidates SET status = 'INTERRUPTED_UNKNOWN', explanation = :explanation, " +
            "finishedAtMs = :now WHERE auditId = :auditId AND status = 'IN_FLIGHT'",
    )
    suspend fun markInFlightInterrupted(auditId: Long, explanation: String, now: Long): Int

    @Query(
        "UPDATE audit_candidates SET status = 'UNVERIFIED_INTERRUPTED', explanation = :explanation, " +
            "finishedAtMs = :now WHERE auditId = :auditId AND status = 'IN_FLIGHT'",
    )
    suspend fun markInFlightUnverifiedInterrupted(auditId: Long, explanation: String, now: Long): Int

    @Query(
        "UPDATE audit_candidates SET status = 'CANCELLED', explanation = :explanation, " +
            "finishedAtMs = :now WHERE auditId = :auditId AND status = 'PENDING'",
    )
    suspend fun cancelPending(auditId: Long, explanation: String, now: Long): Int

    @Query("DELETE FROM audit_candidates")
    suspend fun deleteAll()
}

@Dao
interface LockoutDao {
    @Insert
    suspend fun insert(event: LockoutEventEntity): Long

    @Query("SELECT * FROM lockout_events WHERE auditId = :auditId ORDER BY detectedAtMs DESC")
    fun observeForAudit(auditId: Long): Flow<List<LockoutEventEntity>>

    @Query("DELETE FROM lockout_events")
    suspend fun deleteAll()
}

@Dao
interface BruteForceSessionDao {
    @Upsert
    suspend fun upsert(session: BruteForceSessionEntity): Long

    @Query("SELECT * FROM brute_force_sessions WHERE bssid = :bssid")
    suspend fun getSession(bssid: String): BruteForceSessionEntity?

    @Query("SELECT * FROM brute_force_sessions WHERE bssid = :bssid")
    fun observeSession(bssid: String): Flow<BruteForceSessionEntity?>

    @Query("SELECT * FROM brute_force_sessions ORDER BY updatedAtMs DESC")
    suspend fun getAllSessions(): List<BruteForceSessionEntity>

    @Query("SELECT * FROM brute_force_sessions WHERE status = 'RUNNING'")
    suspend fun getRunningSessions(): List<BruteForceSessionEntity>

    @Query(
        "UPDATE brute_force_sessions SET status = :status, updatedAtMs = :now, " +
            "finishedAtMs = CASE WHEN :status = 'SUCCESS' OR :status = 'STOPPED' OR :status = 'LOCKED' " +
            "THEN :now ELSE finishedAtMs END WHERE bssid = :bssid"
    )
    suspend fun updateStatus(bssid: String, status: String, now: Long): Int

    @Query(
        "UPDATE brute_force_sessions SET currentPinIndex = :index, pinsAttempted = :attempted, " +
            "pinsSucceeded = :succeeded, pinsFailed = :failed, updatedAtMs = :now WHERE bssid = :bssid"
    )
    suspend fun updateProgress(
        bssid: String, index: Int, attempted: Int, succeeded: Int, failed: Int, now: Long
    ): Int

    @Query(
        "UPDATE brute_force_sessions SET successPin = :pin, successMethod = :method, " +
            "successAtMs = :atMs, status = 'SUCCESS', updatedAtMs = :now WHERE bssid = :bssid"
    )
    suspend fun recordSuccess(
        bssid: String, pin: String, method: String, atMs: Long, now: Long
    ): Int

    @Query(
        "UPDATE brute_force_sessions SET cooldownUntilMs = :until, lockoutKind = :kind, " +
            "lockoutDetectedAtMs = :detectedAt, status = 'LOCKED', updatedAtMs = :now WHERE bssid = :bssid"
    )
    suspend fun recordLockout(
        bssid: String, until: Long, kind: String, detectedAt: Long, now: Long
    ): Int

    @Query(
        "UPDATE brute_force_sessions SET status = 'COOLDOWN_EXPIRED', updatedAtMs = :now " +
            "WHERE bssid = :bssid AND status = 'LOCKED'"
    )
    suspend fun markCooldownExpired(bssid: String, now: Long): Int

    @Query(
        "UPDATE brute_force_sessions SET status = 'INTERRUPTED', updatedAtMs = :now " +
            "WHERE bssid = :bssid AND status = 'RUNNING'"
    )
    suspend fun markRunningAsInterrupted(bssid: String, now: Long): Int

    @Query("DELETE FROM brute_force_sessions WHERE bssid = :bssid")
    suspend fun deleteSession(bssid: String): Int

    @Query("DELETE FROM brute_force_sessions")
    suspend fun deleteAll()
}

@Dao
interface BruteForceAttemptDao {
    @Insert
    suspend fun insertAll(attempts: List<BruteForceAttemptEntity>): List<Long>

    @Insert
    suspend fun insert(attempt: BruteForceAttemptEntity): Long

    @Update
    suspend fun update(attempt: BruteForceAttemptEntity): Int

    @Query("SELECT * FROM brute_force_attempts WHERE bssid = :bssid ORDER BY sequenceIndex ASC")
    suspend fun getAttempts(bssid: String): List<BruteForceAttemptEntity>

    @Query(
        "SELECT * FROM brute_force_attempts WHERE bssid = :bssid AND sequenceIndex = :index"
    )
    suspend fun getAttempt(bssid: String, index: Int): BruteForceAttemptEntity?

    @Query(
        "SELECT * FROM brute_force_attempts WHERE bssid = :bssid AND status = 'SUCCESS' " +
            "ORDER BY sequenceIndex ASC LIMIT 1"
    )
    suspend fun getFirstSuccess(bssid: String): BruteForceAttemptEntity?

    @Query(
        "SELECT COUNT(*) FROM brute_force_attempts WHERE bssid = :bssid AND status = 'FAILED'"
    )
    suspend fun countFailed(bssid: String): Int

    @Query(
        "SELECT COUNT(*) FROM brute_force_attempts WHERE bssid = :bssid AND status = 'SUCCESS'"
    )
    suspend fun countSucceeded(bssid: String): Int

    @Query(
        "SELECT COUNT(*) FROM brute_force_attempts WHERE bssid = :bssid AND status = 'UNTESTED'"
    )
    suspend fun countUntested(bssid: String): Int

    @Query(
        "UPDATE brute_force_attempts SET status = 'TESTED', attemptedAtMs = :now, " +
            "pin = :pin, wasPhysicalAttempt = true WHERE bssid = :bssid AND sequenceIndex = :index"
    )
    suspend fun markAttempted(bssid: String, index: Int, pin: String, now: Long): Int

    @Query(
        "UPDATE brute_force_attempts SET status = 'FAILED', attemptedAtMs = :now, " +
            "configError = :configError WHERE bssid = :bssid AND sequenceIndex = :index"
    )
    suspend fun markFailed(
        bssid: String, index: Int, now: Long, configError: String?
    ): Int

    @Query(
        "UPDATE brute_force_attempts SET status = 'FAILED_LOCKOUT', attemptedAtMs = :now, " +
            "configError = :configError WHERE bssid = :bssid AND sequenceIndex = :index"
    )
    suspend fun markFailedLockout(
        bssid: String, index: Int, now: Long, configError: String?
    ): Int

    @Query(
        "UPDATE brute_force_attempts SET status = 'SUCCESS', attemptedAtMs = :now " +
            "WHERE bssid = :bssid AND sequenceIndex = :index"
    )
    suspend fun markSucceeded(bssid: String, index: Int, now: Long): Int

    @Query(
        "UPDATE brute_force_attempts SET status = 'INTERRUPTED_UNKNOWN', attemptedAtMs = :now " +
            "WHERE bssid = :bssid AND sequenceIndex = :index AND status = 'TESTED'"
    )
    suspend fun markInFlightInterrupted(bssid: String, index: Int, now: Long): Int

    @Query(
        "UPDATE brute_force_attempts SET status = 'UNTESTED' WHERE bssid = :bssid AND " +
            "status IN ('FAILED', 'FAILED_LOCKOUT') AND sequenceIndex > :afterIndex"
    )
    suspend fun resetAfterIndex(bssid: String, afterIndex: Int): Int

    @Query("DELETE FROM brute_force_attempts WHERE bssid = :bssid")
    suspend fun deleteAttempts(bssid: String): Int

    @Query("DELETE FROM brute_force_attempts")
    suspend fun deleteAll()
}
