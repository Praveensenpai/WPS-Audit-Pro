package com.neko.wpsaudit.core.util

import com.neko.wpsaudit.data.db.CandidateEntity
import com.neko.wpsaudit.data.db.RouterEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidatePlannerTest {
    private val bssid = "b4:86:18:7f:65:a3"

    private fun router(
        bssid: String = this.bssid,
        configMethods: String? = "Display, PBC, Keypad",
        wpsSupported: Boolean = true,
    ) = RouterEntity(
        bssid = bssid,
        ssid = "Excitel_Prashant_2.4",
        wpsSupported = wpsSupported,
        configMethods = configMethods,
        cooldownSeconds = 300,
        lastScannedAtMs = 100L,
        firstSeenAtMs = 100L,
        updatedAtMs = 100L,
    )

    private fun failure(
        pin: String,
        method: CandidateMethod = CandidateMethod.CURATED_DEFAULT,
        finishedAtMs: Long? = 500L,
    ) = CandidateEntity(
        id = 1,
        auditId = 1,
        bssid = bssid,
        orderIndex = 0,
        pin = pin,
        wirePin = pin,
        method = method.name,
        label = "Failed candidate",
        priority = method.sortPriority,
        status = CandidateStatus.FAILED.name,
        finishedAtMs = finishedAtMs,
    )

    private fun success(
        pin: String,
        method: CandidateMethod,
        finishedAtMs: Long = 1_000L,
        label: String = method.name,
    ) = CandidateEntity(
        id = 2,
        auditId = 1,
        bssid = bssid,
        orderIndex = 0,
        pin = pin,
        wirePin = if (method == CandidateMethod.PBC) null else pin,
        method = method.name,
        label = label,
        priority = method.sortPriority,
        status = CandidateStatus.SUCCESS.name,
        finishedAtMs = finishedAtMs,
    )

    @Test
    fun previousSuccessIsAlwaysIncludedFirstEvenWhenOtherMethodsOff() {
        val request = AuditPlanRequest(
            manualPin = "83490910",
            includeCuratedDefaults = false,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val plan = CandidatePlanner.buildPlan(
            router = router(),
            request = request,
            knownFailures = emptyList(),
            previousSuccesses = listOf(success("12345670", CandidateMethod.MANUAL_PIN)),
            now = 2_000L,
        )
        assertEquals(2, plan.size)
        val first = plan[0]
        assertEquals("12345670", first.pin)
        assertEquals(CandidateMethod.MANUAL_PIN, first.method)
        assertEquals(0, first.priority)
        assertTrue(first.previouslySucceeded)
        assertTrue(first.label.startsWith("Previously successful"))
        assertEquals(CandidateStatus.PENDING, first.status)

        assertEquals("83490910", plan[1].pin)
        assertEquals(CandidateMethod.MANUAL_PIN, plan[1].method)
        assertFalse(plan[1].previouslySucceeded)
    }

    @Test
    fun previouslySucceededPinIsNotDuplicatedByLaterMethods() {
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
        )
        val plan = CandidatePlanner.buildPlan(
            router = router(),
            request = request,
            knownFailures = emptyList(),
            previousSuccesses = listOf(success("12345670", CandidateMethod.MANUAL_PIN)),
            now = 2_000L,
        )
        assertEquals(1, plan.count { it.pin == "12345670" })
        assertTrue(plan.first().previouslySucceeded)
        // Curated defaults other than 12345670 remain pending; the already
        // attempted/previously successful pin is not listed twice.
        assertEquals(19, plan.count { it.method == CandidateMethod.CURATED_DEFAULT })
        assertEquals(20, plan.size)
    }

    @Test
    fun previouslySucceededPbcOnlyIncludedWhenPbcSelected() {
        val pbcSuccess = success(
            pin = CandidatePlanner.PBC_DISPLAY,
            method = CandidateMethod.PBC,
            finishedAtMs = 3_000L,
            label = "Push button (PBC)",
        )
        val withoutPbc = CandidatePlanner.buildPlan(
            router = router(),
            request = AuditPlanRequest(
                manualPin = "12345670",
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
                includePbc = false,
            ),
            knownFailures = emptyList(),
            previousSuccesses = listOf(pbcSuccess),
            now = 4_000L,
        )
        assertEquals(listOf("12345670"), withoutPbc.map { it.pin })
        assertFalse(withoutPbc.any { it.method == CandidateMethod.PBC })

        val withPbc = CandidatePlanner.buildPlan(
            router = router(),
            request = AuditPlanRequest(
                manualPin = "12345670",
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
                includePbc = true,
            ),
            knownFailures = emptyList(),
            previousSuccesses = listOf(pbcSuccess),
            now = 4_000L,
        )
        assertEquals(CandidatePlanner.PBC_DISPLAY, withPbc.first().pin)
        assertEquals(CandidateMethod.PBC, withPbc.first().method)
        assertTrue(withPbc.first().previouslySucceeded)
        assertEquals(1, withPbc.count { it.method == CandidateMethod.PBC })
    }

    @Test
    fun knownFailuresAreSkippedWithVisibleReasonAndNeverPending() {
        val known = failure("12345670", CandidateMethod.MANUAL_PIN, finishedAtMs = 1_234L)
        val request = AuditPlanRequest(
            manualPin = "12345670",
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            importedPins = emptyList(),
            includeNullPin = false,
        )
        val plan = CandidatePlanner.buildPlan(
            router = router(),
            request = request,
            knownFailures = listOf(known),
            previousSuccesses = emptyList(),
            now = 2_000L,
        )
        val skipped = plan.first { it.pin == "12345670" }
        assertEquals(CandidateStatus.SKIPPED_KNOWN_FAILURE, skipped.status)
        assertNotNull(skipped.explanation)
        assertTrue(skipped.explanation!!.contains("Skipped"))
        assertTrue(skipped.explanation!!.contains("never repeated automatically"))
        assertEquals(1, plan.count { it.pin == "12345670" })
        assertTrue(plan.drop(1).all { it.status == CandidateStatus.PENDING })
    }

    @Test
    fun selectedMethodsAreOrderedAndDeduplicatedByPin() {
        // 11223344 is checksum-valid; 20172527 duplicates a curated default;
        // 11223345 fails the checksum and must be dropped.
        val imported = listOf("11223344", "20172527", "11223345")
        val request = AuditPlanRequest(
            manualPin = "83490910",
            includeCuratedDefaults = true,
            includeBssidDerived = true,
            importedPins = imported,
            includeNullPin = true,
            includePixieDust = false,
            includePbc = true,
        )
        val plan = CandidatePlanner.buildPlan(router(), request, emptyList(), emptyList(), 2_000L)
        val pins = plan.map { it.pin }
        assertEquals(pins.size, pins.distinct().size)
        assertTrue(pins.none { it == "11223345" })

        val manualIndex = pins.indexOf("83490910")
        val curatedIndex = plan.indexOfFirst { it.method == CandidateMethod.CURATED_DEFAULT }
        val derivedIndex = plan.indexOfFirst { it.method == CandidateMethod.BSSID_DERIVED }
        val importedIndex = plan.indexOfFirst { it.method == CandidateMethod.IMPORTED_PIN }
        val nullIndex = plan.indexOfFirst { it.method == CandidateMethod.NULL_PIN }
        val pbcIndex = plan.indexOfFirst { it.method == CandidateMethod.PBC }
        assertTrue(manualIndex in 0 until curatedIndex)
        assertTrue(curatedIndex < derivedIndex)
        assertTrue(derivedIndex < importedIndex)
        assertTrue(importedIndex < nullIndex)
        assertTrue(nullIndex < pbcIndex)
        assertEquals(CandidateMethod.IMPORTED_PIN, plan[importedIndex].method)
        assertEquals("11223344", plan[importedIndex].pin)
        assertTrue(pins.contains("20172527"))
        assertEquals(1, pins.count { it == "20172527" })
        assertEquals(CandidatePlanner.NULL_PIN_DISPLAY, plan[nullIndex].pin)
        assertEquals("", plan[nullIndex].wirePin)
    }

    @Test
    fun importedListIsValidatedDistinctAndNotCapped() {
        val valid = (1..25).map { PinUtils.buildPin((1_000_000 + it).toString()) }
        val request = AuditPlanRequest(
            includeCuratedDefaults = false,
            includeBssidDerived = false,
            importedPins = listOf("12345678") + valid + valid.first(),
            includeNullPin = false,
        )
        val plan = CandidatePlanner.buildPlan(router(), request, emptyList(), emptyList(), 2_000L)
        assertEquals(25, plan.size)
        assertTrue(plan.all { it.method == CandidateMethod.IMPORTED_PIN })
        assertEquals(valid, plan.map { it.pin })
    }

    @Test
    fun pbcIsMarkedUnsupportedWhenNotAdvertised() {
        val notAdvertised = CandidatePlanner.buildPlan(
            router = router(configMethods = "Label, Keypad"),
            request = AuditPlanRequest(
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
                includePbc = true,
            ),
            knownFailures = emptyList(),
            previousSuccesses = emptyList(),
            now = 2_000L,
        )
        assertEquals(1, notAdvertised.size)
        assertEquals(CandidateStatus.UNSUPPORTED, notAdvertised.first().status)
        assertTrue(notAdvertised.first().explanation!!.contains("not sent"))

        val advertised = CandidatePlanner.buildPlan(
            router = router(configMethods = "Display, Virtual Push Button"),
            request = AuditPlanRequest(
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
                includePbc = true,
            ),
            knownFailures = emptyList(),
            previousSuccesses = emptyList(),
            now = 2_000L,
        )
        assertEquals(CandidateStatus.PENDING, advertised.first().status)
        assertTrue(CandidatePlanner.advertisesPbc(router(configMethods = "PBC")))
    }

    @Test
    fun pixieProbeAvoidsSelectedAndKnownFailedPins() {
        val request = AuditPlanRequest(
            includeCuratedDefaults = true,
            includeBssidDerived = false,
            includeNullPin = false,
            includePixieDust = true,
        )
        val known = listOf(failure("00000000", CandidateMethod.CURATED_DEFAULT))
        val plan = CandidatePlanner.buildPlan(router(), request, known, emptyList(), 2_000L)
        val pixie = plan.first { it.method == CandidateMethod.PIXIE_DUST }
        assertEquals(CandidateStatus.PENDING, pixie.status)
        assertTrue(PinUtils.isValidPin(pixie.pin))
        assertFalse(pixie.pin in PinUtils.curatedDefaultPins)
        assertFalse(pixie.pin == "00000000")
        assertEquals(pixie.pin, pixie.wirePin)
        assertTrue(pixie.label.startsWith("Pixie Dust probe"))
    }

    @Test
    fun pixieProbeUnavailableWhenEveryProbePinIsExhausted() {
        val r = router()
        val allProbePins = (
            PinUtils.curatedDefaultPins +
                PinUtils.deriveBssidPins(r.bssid).map { it.pin } +
                PinUtils.repeatedDigitPins()
            ).distinct()
        val known = allProbePins.map { failure(it) }
        val plan = CandidatePlanner.buildPlan(
            router = r,
            request = AuditPlanRequest(
                includeCuratedDefaults = false,
                includeBssidDerived = false,
                includeNullPin = false,
                includePixieDust = true,
            ),
            knownFailures = known,
            previousSuccesses = emptyList(),
            now = 2_000L,
        )
        assertEquals(1, plan.size)
        assertEquals(CandidateMethod.PIXIE_DUST, plan.first().method)
        assertEquals(CandidateStatus.UNSUPPORTED, plan.first().status)
        assertTrue(plan.first().explanation!!.contains("No untried valid PIN"))
    }
}
