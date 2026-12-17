package com.neko.wpsaudit.core.util

import java.util.Locale

object PinUtils {
    val curatedDefaultPins: List<String> = listOf(
        "12345670", "00000000", "31957199", "20172527", "34259283",
        "10864111", "54172326", "62327145", "46264848", "18297492",
        "29342273", "76229909", "88202907", "15624697", "16538061",
        "13409708", "18836486", "47148826", "68175542", "77828491",
    )

    private val pinRegex = Regex("^\\d{8}$")

    fun checksumDigit(firstSeven: String): Int {
        require(firstSeven.length == 7 && firstSeven.all(Char::isDigit)) { "First seven PIN digits are required" }
        var x = firstSeven.toInt()
        var sum = 0
        var weight = 3
        repeat(7) {
            sum += (x % 10) * weight
            x /= 10
            weight = if (weight == 3) 1 else 3
        }
        return (10 - (sum % 10)) % 10
    }

    fun isValidPin(pin: String): Boolean {
        if (!pinRegex.matches(pin)) return false
        return checksumDigit(pin.substring(0, 7)) == pin[7].digitToInt()
    }

    fun buildPin(firstSeven: String): String {
        val safe = firstSeven.padStart(7, '0').take(7)
        return safe + checksumDigit(safe)
    }

    fun parseImportedPins(text: String): ImportedParseResult {
        val valid = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var invalid = 0
        var duplicate = 0

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val token = line.substringBefore(' ').substringBefore('\t').trim()
            if (!isValidPin(token)) {
                invalid++
                return@forEach
            }
            if (!seen.add(token)) {
                duplicate++
                return@forEach
            }
            valid += token
        }
        return ImportedParseResult(
            pins = valid,
            invalidLines = invalid,
            duplicateLines = duplicate,
            overLimitLines = 0,
        )
    }

    data class ImportedParseResult(
        val pins: List<String>,
        val invalidLines: Int,
        val duplicateLines: Int,
        val overLimitLines: Int,
    ) {
        val skippedLines: Int get() = invalidLines + duplicateLines + overLimitLines
    }

    data class DerivedPin(val algorithm: String, val pin: String)

    fun deriveBssidPins(bssid: String): List<DerivedPin> {
        val hex = bssid.replace(":", "").replace("-", "").uppercase(Locale.US)
        if (!Regex("^[0-9A-F]{12}$").matches(hex)) return emptyList()
        val bytes = (0 until 6).map { hex.substring(it * 2, it * 2 + 2).toInt(16) }
        val candidates = linkedSetOf<DerivedPin>()

        fun add(algorithm: String, value: String?) {
            if (value != null && isValidPin(value)) {
                candidates += DerivedPin(algorithm, value)
            }
        }

        // 24-bit (last three bytes)
        runCatching {
            val v = hex.substring(6, 12).toLong(16) % 10_000_000L
            add("24-bit", buildPin(v.toString().padStart(7, '0')))
        }
        // 28-bit (last 7 hex nibbles)
        runCatching {
            val v = hex.substring(5, 12).toLong(16) % 10_000_000L
            add("28-bit", buildPin(v.toString().padStart(7, '0')))
        }
        // 32-bit (reference implementation parses the fifth nibble in base 15,
        // so BSSIDs with an F nibble in that position do not produce a value)
        runCatching {
            val nibble = hex.substring(4, 5).toInt(15)
            val v = ((nibble * 8_435_456L) + (hex.substring(5, 12).toLong(16) % 10_000_000L)) % 10_000_000L
            add("32-bit", buildPin(v.toString().padStart(7, '0')))
        }
        // 36-bit, 40-bit, 44-bit, 48-bit
        mapOf(
            "36-bit" to 3,
            "40-bit" to 2,
            "44-bit" to 1,
            "48-bit" to 0,
        ).forEach { (label, start) ->
            runCatching {
                val v = hex.substring(start, 12).toLong(16) % 10_000_000L
                add(label, buildPin(v.toString().padStart(7, '0')))
            }
        }
        // Asus
        runCatching {
            var acc = 0
            val sum = bytes.drop(1).sum()
            repeat(7) { index ->
                val value = (bytes[index % 6] + bytes[5]) % (10 - ((index + sum) % 7))
                acc = acc * 10 + value
            }
            val seven = acc.toString().padStart(7, '0').takeLast(7)
            add("Asus", seven + checksumDigit(seven))
        }
        // Airocon
        runCatching {
            val firstSeven = (0 until 6).map { i -> ((bytes[i] + bytes[(i + 1) % 6]) % 10).toString() }
                .joinToString("").take(6)
            val seven = firstSeven + ((bytes[0] + bytes[1]) % 10).toString()
            add("Airocon", seven.take(7) + checksumDigit(seven.take(7)))
        }
        // D-Link and D-Link + 1
        listOf("D-Link" to 0L, "D-Link+1" to 1L).forEach { (label, bump) ->
            runCatching {
                val lastThreeBytes = hex.substring(6, 12).toLong(16)
                val i21 = (((lastThreeBytes + bump) xor 5_614_165L) % 100_000_000L).toInt()
                val lowNibble = i21 and 15
                var i23 = (i21 xor ((lowNibble shl 4) + (lowNibble shl 8) + (lowNibble shl 12) +
                    (lowNibble shl 16) + (lowNibble shl 20))) % 10_000_000
                if (i23 < 1_000_000) i23 += ((i23 % 9) * 1_000_000) + 1_000_000
                val seven = (i23 % 10_000_000).toString().padStart(7, '0')
                add(label, seven + checksumDigit(seven))
            }
        }
        // EasyBox
        runCatching {
            val suffix = hex.substring(8, 12)
            val decimal = String.format(Locale.US, "%05d", suffix.toInt(16))
            val d1 = decimal[1].digitToInt()
            val d2 = decimal[2].digitToInt()
            val d3 = decimal[3].digitToInt()
            val d4 = decimal[4].digitToInt()
            val s0 = suffix[0].digitToInt(16)
            val s1 = suffix[1].digitToInt(16)
            val s2 = suffix[2].digitToInt(16)
            val s3 = suffix[3].digitToInt(16)
            val i10 = (d1 + d2 + s2 + s3) % 16
            val i11 = (d3 + d4 + s0 + s1) % 16
            val combined = listOf(
                d4 xor i10,
                d3 xor i10,
                s1 xor i11,
                i11 xor s2,
                d4 xor s2,
                s3 xor d3,
                i10 xor d2,
            ).joinToString("") { it.toString(16) }
            val value = combined.toLong(16) % 10_000_000L
            val seven = value.toString().padStart(7, '0')
            add("EasyBox", seven + checksumDigit(seven))
        }
        // TrendNet (last three BSSID bytes reversed)
        runCatching {
            val lastThreeBytes = hex.substring(6, 12)
            val reversed = lastThreeBytes.substring(4, 6) +
                lastThreeBytes.substring(2, 4) +
                lastThreeBytes.substring(0, 2)
            val value = reversed.toLong(16) % 10_000_000L
            add("TrendNet", buildPin(value.toString().padStart(7, '0')))
        }
        return candidates.toList()
    }

    fun repeatedDigitPins(): List<String> = (1..9).map { digit ->
        buildPin(digit.toString().repeat(7))
    }
}
