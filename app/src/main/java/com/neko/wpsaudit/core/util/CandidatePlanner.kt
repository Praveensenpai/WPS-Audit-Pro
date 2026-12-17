package com.neko.wpsaudit.core.util

import com.neko.wpsaudit.data.db.CandidateEntity
import com.neko.wpsaudit.data.db.RouterEntity
import java.util.Locale

data class AuditPlanRequest(
    val manualPin: String? = null,
    val includeCuratedDefaults: Boolean = true,
    val includeBssidDerived: Boolean = true,
    val importedPins: List<String> = emptyList(),
    val includeNullPin: Boolean = true,
    val includePixieDust: Boolean = false,
    val includePbc: Boolean = false,
    val includeBruteForce: Boolean = false,
) {
    fun selectedMethodTokens(): String = buildList {
        if (!manualPin.isNullOrBlank()) add(CandidateMethod.MANUAL_PIN.name)
        if (includeCuratedDefaults) add(CandidateMethod.CURATED_DEFAULT.name)
        if (includeBssidDerived) add(CandidateMethod.BSSID_DERIVED.name)
        if (importedPins.isNotEmpty()) add(CandidateMethod.IMPORTED_PIN.name)
        if (includeNullPin) add(CandidateMethod.NULL_PIN.name)
        if (includePixieDust) add(CandidateMethod.PIXIE_DUST.name)
        if (includePbc) add(CandidateMethod.PBC.name)
        if (includeBruteForce) add(CandidateMethod.BRUTE_FORCE.name)
    }.joinToString(",")
}

data class PlannedCandidate(
    val pin: String,
    val wirePin: String?,
    val method: CandidateMethod,
    val label: String,
    val priority: Int,
    val previouslySucceeded: Boolean,
    val status: CandidateStatus,
    val explanation: String?,
)

object CandidatePlanner {
    const val NULL_PIN_DISPLAY = "NULL PIN"
    const val PBC_DISPLAY = "PBC (push button)"

    fun buildPlan(
        router: RouterEntity,
        request: AuditPlanRequest,
        knownFailures: List<CandidateEntity>,
        previousSuccesses: List<CandidateEntity>,
        now: Long,
    ): List<PlannedCandidate> {
        val knownByPin = linkedMapOf<String, CandidateEntity>()
        knownFailures.forEach { failure -> if (!knownByPin.containsKey(failure.pin)) knownByPin[failure.pin] = failure }
        val result = mutableListOf<PlannedCandidate>()
        val seen = mutableSetOf<String>()

        fun skipExplanation(failure: CandidateEntity): String {
            val whenText = failure.finishedAtMs?.let(TimeFormat::formatShort) ?: "earlier"
            return "Skipped: PIN ${failure.pin} already failed on this router via ${failure.method} ($whenText). Known failures are never repeated automatically."
        }

        fun addCandidate(
            pin: String,
            wirePin: String?,
            method: CandidateMethod,
            label: String,
            priority: Int,
            previouslySucceeded: Boolean = false,
            presetStatus: CandidateStatus? = null,
            presetExplanation: String? = null,
        ) {
            val key = when (method) {
                CandidateMethod.PIXIE_DUST -> "__pixie_dust__"
                else -> pin
            }
            if (!seen.add(key)) return
            val known = knownByPin[pin]
            val status: CandidateStatus
            val explanation: String?
            when {
                presetStatus != null -> {
                    status = presetStatus
                    explanation = presetExplanation
                }
                known != null -> {
                    status = CandidateStatus.SKIPPED_KNOWN_FAILURE
                    explanation = skipExplanation(known)
                }
                else -> {
                    status = CandidateStatus.PENDING
                    explanation = null
                }
            }
            result += PlannedCandidate(
                pin = pin,
                wirePin = wirePin,
                method = method,
                label = label,
                priority = priority,
                previouslySucceeded = previouslySucceeded,
                status = status,
                explanation = explanation,
            )
        }

        // 1. Previously successful configurations are retried first (except PBC unless selected).
        previousSuccesses
            .sortedByDescending { it.finishedAtMs ?: 0L }
            .distinctBy { it.pin }
            .forEach { success ->
                val method = runCatching { CandidateMethod.valueOf(success.method) }.getOrNull()
                    ?: CandidateMethod.MANUAL_PIN
                if (method == CandidateMethod.PBC && !request.includePbc) return@forEach
                val label = "Previously successful • ${success.label}" +
                    if (method == CandidateMethod.PBC) "" else " (${success.pin})"
                addCandidate(
                    pin = success.pin,
                    wirePin = success.wirePin,
                    method = method,
                    label = label,
                    priority = 0,
                    previouslySucceeded = true,
                )
            }

        // 2. Manual PIN
        val manual = request.manualPin?.trim().orEmpty()
        if (manual.isNotEmpty() && PinUtils.isValidPin(manual)) {
            addCandidate(
                pin = manual,
                wirePin = manual,
                method = CandidateMethod.MANUAL_PIN,
                label = "Manual PIN",
                priority = CandidateMethod.MANUAL_PIN.sortPriority,
            )
        }

        // 3. Curated defaults
        if (request.includeCuratedDefaults) {
            PinUtils.curatedDefaultPins.forEach { pin ->
                addCandidate(
                    pin = pin,
                    wirePin = pin,
                    method = CandidateMethod.CURATED_DEFAULT,
                    label = "Curated default",
                    priority = CandidateMethod.CURATED_DEFAULT.sortPriority,
                )
            }
        }

        // 4. BSSID-derived vendor PINs
        if (request.includeBssidDerived) {
            PinUtils.deriveBssidPins(router.bssid).forEach { derived ->
                addCandidate(
                    pin = derived.pin,
                    wirePin = derived.pin,
                    method = CandidateMethod.BSSID_DERIVED,
                    label = "BSSID-derived • ${derived.algorithm}",
                    priority = CandidateMethod.BSSID_DERIVED.sortPriority,
                )
            }
        }

        // 5. Imported PIN list (no arbitrary cap — dataset management is separate)
        request.importedPins
            .filter(PinUtils::isValidPin)
            .distinct()
            .forEach { pin ->
                addCandidate(
                    pin = pin,
                    wirePin = pin,
                    method = CandidateMethod.IMPORTED_PIN,
                    label = "Imported list",
                    priority = CandidateMethod.IMPORTED_PIN.sortPriority,
                )
            }

        // 6. NULL PIN
        if (request.includeNullPin) {
            addCandidate(
                pin = NULL_PIN_DISPLAY,
                wirePin = "",
                method = CandidateMethod.NULL_PIN,
                label = "NULL PIN (empty PIN)",
                priority = CandidateMethod.NULL_PIN.sortPriority,
            )
        }

        // 7. Pixie Dust probe (single probe, offline recovery, then explicit recovered-PIN test)
        if (request.includePixieDust) {
            val selectedPins = seen.toSet()
            val probePin = choosePixieProbePin(router.bssid, knownByPin.keys, selectedPins)
            if (probePin == null) {
                addCandidate(
                    pin = "PIXIE DUST",
                    wirePin = null,
                    method = CandidateMethod.PIXIE_DUST,
                    label = "Pixie Dust probe unavailable",
                    priority = CandidateMethod.PIXIE_DUST.sortPriority,
                    presetStatus = CandidateStatus.UNSUPPORTED,
                    presetExplanation = "No untried valid PIN is available for a Pixie Dust probe; refusing to repeat known failures.",
                )
            } else {
                addCandidate(
                    pin = probePin,
                    wirePin = probePin,
                    method = CandidateMethod.PIXIE_DUST,
                    label = "Pixie Dust probe ($probePin)",
                    priority = CandidateMethod.PIXIE_DUST.sortPriority,
                )
            }
        }

        // 8. Push button (PBC)
        if (request.includePbc) {
            if (!advertisesPbc(router)) {
                addCandidate(
                    pin = PBC_DISPLAY,
                    wirePin = null,
                    method = CandidateMethod.PBC,
                    label = "Push button (PBC)",
                    priority = CandidateMethod.PBC.sortPriority,
                    presetStatus = CandidateStatus.UNSUPPORTED,
                    presetExplanation = "Router does not advertise PBC in its WPS Config Methods; PBC command was not sent.",
                )
            } else {
                addCandidate(
                    pin = PBC_DISPLAY,
                    wirePin = null,
                    method = CandidateMethod.PBC,
                    label = "Push button (PBC)",
                    priority = CandidateMethod.PBC.sortPriority,
                )
            }
        }
        return result
    }

    fun advertisesPbc(router: RouterEntity): Boolean {
        val methods = router.configMethods?.lowercase(Locale.US).orEmpty()
        return methods.contains("pbc") || methods.contains("push button")
    }

    private fun choosePixieProbePin(
        bssid: String,
        knownFailedPins: Set<String>,
        selectedPins: Set<String>,
    ): String? {
        val pool = buildList {
            addAll(PinUtils.curatedDefaultPins)
            addAll(PinUtils.deriveBssidPins(bssid).map { it.pin })
            addAll(PinUtils.repeatedDigitPins())
        }
        return pool.firstOrNull { pin ->
            PinUtils.isValidPin(pin) &&
                pin !in knownFailedPins &&
                pin !in selectedPins &&
                pin != NULL_PIN_DISPLAY &&
                pin != PBC_DISPLAY
        }
    }
}
