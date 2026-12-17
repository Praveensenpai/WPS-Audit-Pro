package com.neko.wpsaudit.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinUtilsTest {
    @Test
    fun checksumAndValidationMatchWpsAlgorithm() {
        assertEquals(0, PinUtils.checksumDigit("1234567"))
        assertEquals("12345670", PinUtils.buildPin("1234567"))
        assertTrue(PinUtils.isValidPin("12345670"))
        assertTrue(PinUtils.isValidPin("00000000"))
        assertFalse(PinUtils.isValidPin("12345678"))
        assertFalse(PinUtils.isValidPin("1234567"))
        assertFalse(PinUtils.isValidPin("1234567a"))
        assertEquals("00000000", PinUtils.buildPin(""))
    }

    @Test
    fun curatedDefaultsAreFiniteValidAndUnique() {
        val pins = PinUtils.curatedDefaultPins
        assertEquals(20, pins.size)
        assertEquals(pins.size, pins.distinct().size)
        pins.forEach { assertTrue("Curated PIN $it must have a valid checksum", PinUtils.isValidPin(it)) }
        assertEquals("12345670", pins.first())
    }

    @Test
    fun repeatedDigitPinsAreValid() {
        val pins = PinUtils.repeatedDigitPins()
        assertEquals(9, pins.size)
        pins.forEach { assertTrue(PinUtils.isValidPin(it)) }
        assertTrue(pins.contains(PinUtils.buildPin("1111111")))
    }

    @Test
    fun importedPinParsingReportsInvalidAndDuplicateLines() {
        val text = buildString {
            appendLine("12345670")
            appendLine("")
            appendLine("12345670") // duplicate
            appendLine("00000000 MyRouter") // first token is used
            appendLine("12345678") // invalid checksum
            appendLine("not-a-pin") // invalid format
            appendLine("31957199")
            appendLine("20172527")
            appendLine("34259283\tignored trailing column")
        }
        val result = PinUtils.parseImportedPins(text)
        assertEquals(listOf("12345670", "00000000", "31957199", "20172527", "34259283"), result.pins)
        assertEquals(2, result.invalidLines)
        assertEquals(1, result.duplicateLines)
        assertEquals(0, result.overLimitLines)
        assertEquals(3, result.skippedLines)
    }

    @Test
    fun importedPinsAreNotCapped() {
        val text = (1..25).joinToString("\n") { index ->
            PinUtils.buildPin((1_000_000 + index).toString())
        }
        val result = PinUtils.parseImportedPins(text)
        assertEquals(25, result.pins.size)
        assertEquals(0, result.overLimitLines)
        assertEquals(0, result.invalidLines)
    }

    @Test
    fun derivedPinsMatchReferenceVendorAlgorithmsForTargetBssid() {
        val expected = mapOf(
            "24-bit" to "83490910",
            "28-bit" to "25668193",
            "32-bit" to "10022757",
            "36-bit" to "08060518",
            "40-bit" to "66199397",
            "44-bit" to "31310437",
            "48-bit" to "96196199",
            "Asus" to "03224274",
            "Airocon" to "48184342",
            "D-Link" to "50241507",
            "D-Link+1" to "39236814",
            "EasyBox" to "99315559",
            "TrendNet" to "07083518",
        )
        val actual = PinUtils.deriveBssidPins("b4:86:18:7f:65:a3").associate { it.algorithm to it.pin }
        assertEquals(expected, actual)
        actual.values.forEach { assertTrue(PinUtils.isValidPin(it)) }
    }

    @Test
    fun derivedPinsMatchReferenceForAdditionalBssids() {
        val lowercaseDashes = PinUtils.deriveBssidPins("00-1d-7e-12-34-56").associate { it.algorithm to it.pin }
        assertEquals(
            mapOf(
                "24-bit" to "11930464",
                "28-bit" to "60740700",
                "32-bit" to "51222628",
                "36-bit" to "96971109",
                "40-bit" to "91738462",
                "44-bit" to "91738462",
                "48-bit" to "91738462",
                "Asus" to "21208164",
                "Airocon" to "95408699",
                "D-Link" to "76465154",
                "D-Link+1" to "66672982",
                "EasyBox" to "02268026",
                "TrendNet" to "56494266",
            ),
            lowercaseDashes,
        )

        val second = PinUtils.deriveBssidPins("12:34:56:78:9A:BC").associate { it.algorithm to it.pin }
        assertEquals("79039321", second["24-bit"])
        assertEquals("07445088", second["32-bit"])
        assertEquals("52910883", second["EasyBox"])
        assertEquals("10426524", second["Asus"])
        assertEquals("23603127", second["TrendNet"])
    }

    @Test
    fun thirtyTwoBitVariantIsSkippedWhenFifthNibbleIsBase15Invalid() {
        val derived = PinUtils.deriveBssidPins("F0:AA:FF:0F:1F:2E").associate { it.algorithm to it.pin }
        assertFalse(derived.containsKey("32-bit"))
        assertEquals("09910225", derived["24-bit"])
        assertEquals("23035935", derived["EasyBox"])
        assertEquals("26450216", derived["Asus"])
        assertEquals("30226074", derived["TrendNet"])
        assertEquals(12, derived.size)
    }

    @Test
    fun invalidBssidProducesNoDerivedPins() {
        assertTrue(PinUtils.deriveBssidPins("not-a-bssid").isEmpty())
        assertTrue(PinUtils.deriveBssidPins("b4:86:18:7f:65").isEmpty())
    }
}
