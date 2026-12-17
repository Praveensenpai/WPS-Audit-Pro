package com.neko.wpsaudit.wps

import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.LockoutKind
import com.neko.wpsaudit.core.util.PinUtils

data class PixieData(
    val enrollleeNonce: String,
    val ownPublicKey: String,
    val peerPublicKey: String,
    val authKey: String,
    val eHash1: String,
    val eHash2: String,
)

data class AttemptOutcome(
    val status: CandidateStatus,
    val explanation: String,
    val passphrase: String? = null,
    val wpsMessage: String? = null,
    val configError: String? = null,
    val lockoutKind: LockoutKind? = null,
    val timedOut: Boolean = false,
    val fatalUnsupported: Boolean = false,
)

/**
 * Parses wpa_supplicant -d -K debug output for one WPS exchange, plus captures
 * the handshake values needed by pixiewps for a later offline Pixie Dust run.
 */
class WpsAttemptLogParser {
    private var credentialReceived = false
    private var networkKey: String? = null
    private var sawSuccessFail = false
    private var sawRejection = false
    private var lastWpsMessage: String? = null
    private var lastConfigError: String? = null
    private var explicitLockoutSeen = false
    private var unsupportedSeen = false
    private var overlapSeen = false

    private var eNonce: String? = null
    private var ownPublicKey: String? = null
    private var peerPublicKey: String? = null
    private var authKey: String? = null
    private var eHash1: String? = null
    private var eHash2: String? = null

    /**
     * True when a PIN rejection was observed. The attempt runner keeps the log
     * open for a brief grace period after this becomes true so a lockout line
     * emitted in the same exchange can still be captured before supplicant stops.
     */
    val rejectionObserved: Boolean
        get() = sawRejection

    val pixieData: PixieData?
        get() = listOf(eNonce, ownPublicKey, peerPublicKey, authKey, eHash1, eHash2)
            .takeIf { values -> values.all { !it.isNullOrBlank() } }
            ?.let { values ->
                PixieData(
                    enrollleeNonce = values[0].orEmpty(),
                    ownPublicKey = values[1].orEmpty(),
                    peerPublicKey = values[2].orEmpty(),
                    authKey = values[3].orEmpty(),
                    eHash1 = values[4].orEmpty(),
                    eHash2 = values[5].orEmpty(),
                )
            }

    fun consume(rawLine: String): AttemptOutcome? {
        val line = rawLine.trim()
        if (line.isEmpty()) return null

        if (line.contains("hexdump")) {
            captureHexDump(line)
        }

        when {
            line.contains("WPS_ENGINE_ERROR") -> {
                unsupportedSeen = true
                return AttemptOutcome(
                    status = CandidateStatus.UNSUPPORTED,
                    explanation = "The WPS engine could not open its control socket: ${line.take(120)}",
                    fatalUnsupported = false,
                )
            }
            line.contains("Network Key - hexdump", ignoreCase = true) -> {
                val key = decodeHexDump(line)
                if (key != null) {
                    networkKey = key
                    credentialReceived = true
                }
                if (credentialReceived && networkKey != null) return successOutcome()
            }
            line.contains("WPS-CRED-RECEIVED") ||
                line.contains("PIN completed using internal Registrar") -> {
                credentialReceived = true
                if (networkKey != null) return successOutcome()
            }
            line.contains("WPS-FAIL", ignoreCase = true) -> {
                return handleWpsFail(line)
            }
            line.contains("WPS-OVERLAP", ignoreCase = true) || line.contains("WPS-PBC-OVERLAP", ignoreCase = true) -> {
                overlapSeen = true
                return AttemptOutcome(
                    status = CandidateStatus.UNSUPPORTED,
                    explanation = "WPS reported a session overlap/busy event. Ensure no other WPS pairing is active and retry later.",
                    fatalUnsupported = false,
                )
            }
            line.contains("does not support WPS", ignoreCase = true) ||
                line.contains("WPS is not supported", ignoreCase = true) -> {
                unsupportedSeen = true
                return AttemptOutcome(
                    status = CandidateStatus.UNSUPPORTED,
                    explanation = "Router/wpa_supplicant reported that WPS is not supported for this target.",
                    fatalUnsupported = true,
                )
            }
            line.contains("AP setup locked", ignoreCase = true) ||
                line.contains("AP Setup is locked", ignoreCase = true) ||
                line.contains("WPS-AP-SETUP-LOCKED", ignoreCase = true) ||
                line.contains("WPS: AP is locked", ignoreCase = true) -> {
                if (!explicitLockoutSeen) {
                    explicitLockoutSeen = true
                    return lockoutOutcome("Router reported that WPS AP setup is locked.")
                }
            }
            Regex("(?i)configuration error\\s+15\\b").containsMatchIn(line) -> {
                if (!explicitLockoutSeen) {
                    explicitLockoutSeen = true
                    lastConfigError = "15"
                    return lockoutOutcome("Router reported WPS Configuration Error 15 (locked).")
                }
            }
            Regex("(?i)configuration error\\s+(?:2|18)\\b").containsMatchIn(line) -> {
                sawRejection = true
                if (lastConfigError == null) {
                    lastConfigError = if (line.contains("18")) "18" else "2"
                }
            }
        }
        return null
    }

    fun finishAfterTimeout(): AttemptOutcome {
        if (credentialReceived || networkKey != null || sawSuccessFail) {
            return checkNotNull(successOutcome()) { "Success flags set but outcome unavailable" }
        }
        if (unsupportedSeen) {
            return AttemptOutcome(
                status = CandidateStatus.UNSUPPORTED,
                explanation = "Router/wpa_supplicant indicated WPS is unsupported.",
                fatalUnsupported = true,
            )
        }
        if (explicitLockoutSeen) {
            return lockoutOutcome("Router reported WPS lockout.")
        }
        if (overlapSeen) {
            return AttemptOutcome(
                status = CandidateStatus.UNSUPPORTED,
                explanation = "WPS reported a session overlap/busy event.",
            )
        }
        if (sawRejection || lastConfigError == "18" || lastConfigError == "2") {
            val errorCode = lastConfigError
            return AttemptOutcome(
                status = CandidateStatus.FAILED,
                explanation = if (errorCode != null) {
                    "Router rejected the PIN (WPS msg=${lastWpsMessage ?: "?"}, config_error=$errorCode)."
                } else {
                    "Router rejected the PIN (WPS msg=${lastWpsMessage ?: "?"})."
                },
                wpsMessage = lastWpsMessage,
                configError = errorCode,
            )
        }
        return AttemptOutcome(
            status = CandidateStatus.UNVERIFIED_INTERRUPTED,
            explanation = "No WPS response within the attempt timeout; PIN was not verified (timeout).",
            wpsMessage = lastWpsMessage,
            configError = lastConfigError,
            timedOut = true,
        )
    }

    fun successOutcome(): AttemptOutcome? {
        if (!(credentialReceived || networkKey != null || sawSuccessFail)) return null
        return AttemptOutcome(
            status = CandidateStatus.SUCCESS,
            explanation = if (networkKey != null) {
                "Router sent WPS credentials; Network Key parsed from supplicant debug hexdump."
            } else {
                "Router reported WPS success (msg=11, config_error=0) without a parseable Network Key hexdump."
            },
            passphrase = networkKey,
            wpsMessage = lastWpsMessage,
            configError = "0",
        )
    }

    private fun handleWpsFail(line: String): AttemptOutcome? {
        val msg = Regex("msg=(\\d+)").find(line)?.groupValues?.get(1)
        val cfg = Regex("config_error=(\\d+)").find(line)?.groupValues?.get(1)
        lastWpsMessage = msg
        if (cfg != null) lastConfigError = cfg
        if (cfg == "15") {
            explicitLockoutSeen = true
            return lockoutOutcome("Router reported WPS lockout (config_error=15).")
        }
        if (cfg == "0" && msg == "11") {
            sawSuccessFail = true
            return successOutcome() ?: AttemptOutcome(
                status = CandidateStatus.SUCCESS,
                explanation = "Router reported WPS success (msg=11, config_error=0).",
                passphrase = networkKey,
                wpsMessage = msg,
                configError = cfg,
            )
        }
        // Record the rejection but do not terminate parsing immediately. Some
        // APs emit their lockout state right after the rejected PIN response.
        sawRejection = true
        if (line.contains("locked", ignoreCase = true)) {
            explicitLockoutSeen = true
            return lockoutOutcome("Router reported that WPS AP setup is locked.")
        }
        return null
    }

    private fun lockoutOutcome(baseExplanation: String): AttemptOutcome {
        return if (sawRejection) {
            AttemptOutcome(
                status = CandidateStatus.FAILED_LOCKOUT,
                explanation = "$baseExplanation This PIN was rejected first, so it is recorded FAILED_LOCKOUT and never retried automatically.",
                wpsMessage = lastWpsMessage,
                configError = "15",
                lockoutKind = LockoutKind.EXPLICIT,
            )
        } else {
            AttemptOutcome(
                status = CandidateStatus.UNVERIFIED_INTERRUPTED,
                explanation = "$baseExplanation Lockout was detected before this PIN could be verified; it is excluded from automatic retry until explicitly requeued.",
                wpsMessage = lastWpsMessage,
                configError = "15",
                lockoutKind = LockoutKind.EXPLICIT,
            )
        }
    }

    private fun captureHexDump(line: String) {
        val value = hexBytesAfterDumpHeader(line) ?: return
        if (value.isBlank()) return
        when {
            line.contains("Enrollee Nonce") -> eNonce = value
            line.contains("DH own Public Key") -> ownPublicKey = value
            line.contains("DH peer Public Key") -> peerPublicKey = value
            line.contains("AuthKey") -> authKey = value
            line.contains("E-Hash1") -> eHash1 = value
            line.contains("E-Hash2") -> eHash2 = value
        }
    }

    private fun hexBytesAfterDumpHeader(line: String): String? {
        val colonIndex = line.indexOf("):")
        if (colonIndex < 0) return null
        return line.substring(colonIndex + 2)
            .filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
            .takeIf { it.isNotEmpty() }
    }

    private fun decodeHexDump(line: String): String? {
        val bytesPart = line.substringAfter("):", "")
        val tokens = bytesPart.trim().split(Regex("\\s+")).filter { it.matches(Regex("[0-9a-fA-F]{2}")) }
        if (tokens.isEmpty()) return null
        val bytes = tokens.map { it.toInt(16).toByte() }.toByteArray()
        val decoded = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull() ?: return null
        val printable = decoded.all { code -> code.code in 32..126 }
        return if (printable) decoded else bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        fun isInterestingLogLine(line: String): Boolean {
            val lower = line.lowercase()
            return lower.contains("wps_engine") ||
                lower.contains("wps:") ||
                lower.contains("wps-") ||
                lower.contains("network key") ||
                lower.contains("config_error") ||
                lower.contains("pixiedust") ||
                lower.contains("wps pin") ||
                lower.contains("pke") ||
                lower.contains("pkr") ||
                lower.contains("e-hash") ||
                lower.contains("authkey") ||
                lower.contains("e-nonce") ||
                lower.contains("wps_reg") ||
                lower.contains("pbc")
        }
    }
}

object PixieOutputParser {
    private val pinRegex = Regex("(?i)WPS\\s*pin\\s*[:=]\\s*'?(\\d{8})'?")

    fun parsePin(output: String): String? {
        return pinRegex.findAll(output)
            .map { it.groupValues[1] }
            .firstOrNull { PinUtils.isValidPin(it) }
    }
}
