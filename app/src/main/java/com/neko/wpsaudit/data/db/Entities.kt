package com.neko.wpsaudit.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "routers")
data class RouterEntity(
    @PrimaryKey val bssid: String,
    val ssid: String,
    val frequencyMhz: Int? = null,
    val signalDbm: Int? = null,
    val channel: Int? = null,
    val wpsSupported: Boolean = false,
    val wpsVersion: String? = null,
    val wpsState: String? = null,
    val configMethods: String? = null,
    val manufacturer: String? = null,
    val modelName: String? = null,
    val modelNumber: String? = null,
    val deviceName: String? = null,
    val serialNumber: String? = null,
    val setupLocked: Boolean = false,
    val cooldownSeconds: Int = 300,
    val lockoutUntilMs: Long? = null,
    val lockoutKind: String? = null,
    val lockoutDetectedAtMs: Long? = null,
    val lastScannedAtMs: Long,
    val firstSeenAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "audits",
    indices = [Index("bssid"), Index("state")],
)
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bssid: String,
    val ssid: String,
    val methodsCsv: String,
    val state: String,
    val attestationAccepted: Boolean,
    val attestationStatement: String,
    val attestationAtMs: Long,
    val createdAtMs: Long,
    val startedAtMs: Long? = null,
    val finishedAtMs: Long? = null,
    val cooldownUntilMs: Long? = null,
    val lockoutKind: String? = null,
    val currentCandidateId: Long? = null,
    val currentPin: String? = null,
    val currentMethod: String? = null,
    val currentLabel: String? = null,
    val successPin: String? = null,
    val successMethod: String? = null,
    val successLabel: String? = null,
    val successAtMs: Long? = null,
    val stopReason: String? = null,
    val stateExplanation: String? = null,
    val totalCandidates: Int = 0,
    val finishedCandidates: Int = 0,
    val physicalAttempts: Int = 0,
    val consecutiveTimeouts: Int = 0,
    val lastErrorCode: String? = null,
)

@Entity(
    tableName = "audit_candidates",
    foreignKeys = [
        ForeignKey(
            entity = AuditEntity::class,
            parentColumns = ["id"],
            childColumns = ["auditId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("auditId"), Index("bssid", "pin", "status")],
)
data class CandidateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val auditId: Long,
    val bssid: String,
    val orderIndex: Int,
    val pin: String,
    val wirePin: String? = pin,
    val method: String,
    val label: String,
    val priority: Int,
    val previouslySucceeded: Boolean = false,
    val status: String,
    val explanation: String? = null,
    val startedAtMs: Long? = null,
    val finishedAtMs: Long? = null,
    val wpsMessage: String? = null,
    val configError: String? = null,
    val wasPhysicalAttempt: Boolean = false,
)

@Entity(
    tableName = "lockout_events",
    foreignKeys = [
        ForeignKey(
            entity = AuditEntity::class,
            parentColumns = ["id"],
            childColumns = ["auditId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("auditId"), Index("bssid")],
)
data class LockoutEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bssid: String,
    val auditId: Long,
    val kind: String,
    val detectedAtMs: Long,
    val cooldownSeconds: Int,
    val cooldownUntilMs: Long,
    val sourcePin: String? = null,
    val sourceMethod: String? = null,
    val explanation: String,
)

data class AuditWithDetails(
    @Embedded val audit: AuditEntity,
    @Relation(parentColumn = "id", entityColumn = "auditId")
    val candidates: List<CandidateEntity>,
    @Relation(parentColumn = "id", entityColumn = "auditId")
    val lockoutEvents: List<LockoutEventEntity>,
)

@Entity(
    tableName = "brute_force_sessions",
    indices = [Index("bssid"), Index("status")],
    foreignKeys = [
        ForeignKey(
            entity = RouterEntity::class,
            parentColumns = ["bssid"],
            childColumns = ["bssid"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class BruteForceSessionEntity(
    @PrimaryKey val bssid: String,
    val ssid: String,
    val status: String, // IDLE, RUNNING, LOCKED, COOLDOWN_EXPIRED, SUCCESS, STOPPED, INTERRUPTED
    val currentPinIndex: Int = 0,
    val pinsAttempted: Int = 0,
    val pinsSucceeded: Int = 0,
    val pinsFailed: Int = 0,
    val successPin: String? = null,
    val successMethod: String? = null,
    val successAtMs: Long? = null,
    val cooldownUntilMs: Long? = null,
    val lockoutKind: String? = null, // EXPLICIT, SUSPECTED_LOCKED
    val lockoutDetectedAtMs: Long? = null,
    val createdAtMs: Long,
    val startedAtMs: Long? = null,
    val finishedAtMs: Long? = null,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "brute_force_attempts",
    indices = [Index("bssid"), Index("sequenceIndex"), Index("status"), Index("bssid", "sequenceIndex")],
    foreignKeys = [
        ForeignKey(
            entity = RouterEntity::class,
            parentColumns = ["bssid"],
            childColumns = ["bssid"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class BruteForceAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bssid: String,
    val sequenceIndex: Int,
    val pin: String,
    val status: String, // UNTESTED, TESTED, FAILED, FAILED_LOCKOUT, SUCCESS, INTERRUPTED_UNKNOWN
    val attemptedAtMs: Long? = null,
    val configError: String? = null,
    val wasPhysicalAttempt: Boolean = false,
)
