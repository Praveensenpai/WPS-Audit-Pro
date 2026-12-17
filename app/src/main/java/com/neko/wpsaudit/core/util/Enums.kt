package com.neko.wpsaudit.core.util

enum class AuditState {
    RUNNING,
    LOCKED,
    COOLDOWN_EXPIRED,
    SUCCESS,
    FAILED,
    UNSUPPORTED,
    STOPPED,
    INTERRUPTED;

    val isActive: Boolean
        get() = this == RUNNING || this == LOCKED

    val allowsResume: Boolean
        get() = this == LOCKED || this == COOLDOWN_EXPIRED || this == INTERRUPTED
}

enum class CandidateStatus {
    PENDING,
    IN_FLIGHT,
    SUCCESS,
    FAILED,
    FAILED_LOCKOUT,
    UNVERIFIED_INTERRUPTED,
    INTERRUPTED_UNKNOWN,
    SKIPPED_KNOWN_FAILURE,
    UNSUPPORTED,
    CANCELLED;

    val isKnownFailure: Boolean
        get() = this == FAILED || this == FAILED_LOCKOUT

    val isTerminal: Boolean
        get() = this != PENDING && this != IN_FLIGHT
}

enum class CandidateMethod(val sortPriority: Int) {
    MANUAL_PIN(10),
    CURATED_DEFAULT(20),
    BSSID_DERIVED(30),
    IMPORTED_PIN(40),
    NULL_PIN(50),
    PIXIE_DUST(60),
    PBC(70),
    BRUTE_FORCE(80),
}

enum class LockoutKind {
    EXPLICIT,
    SUSPECTED_LOCKED,
}

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

enum class BruteForceSessionStatus {
    IDLE,
    RUNNING,
    LOCKED,
    COOLDOWN_EXPIRED,
    SUCCESS,
    STOPPED,
    INTERRUPTED;

    val isActive: Boolean
        get() = this == RUNNING || this == LOCKED

    val allowsResume: Boolean
        get() = this == LOCKED || this == COOLDOWN_EXPIRED || this == INTERRUPTED || this == IDLE
}

enum class BruteForceAttemptStatus {
    UNTESTED,
    TESTED,
    FAILED,
    FAILED_LOCKOUT,
    SUCCESS,
    INTERRUPTED_UNKNOWN;

    val isTerminal: Boolean
        get() = this != UNTESTED && this != TESTED
}

data class PinCandidateDraft(
    val pin: String,
    val wirePin: String? = pin,
    val method: CandidateMethod,
    val label: String,
    val priority: Int,
)

fun String.toCandidateMethod(): CandidateMethod = CandidateMethod.valueOf(this)

fun String.toAuditState(): AuditState = AuditState.entries.firstOrNull { it.name == this } ?: AuditState.FAILED

fun String.toCandidateStatus(): CandidateStatus = CandidateStatus.entries.firstOrNull { it.name == this } ?: CandidateStatus.CANCELLED

fun String?.toLockoutKind(): LockoutKind? = this?.let { value -> LockoutKind.entries.firstOrNull { it.name == value } }
