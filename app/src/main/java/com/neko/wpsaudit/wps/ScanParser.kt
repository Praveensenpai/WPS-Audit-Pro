package com.neko.wpsaudit.wps

data class ScannedNetwork(
    val bssid: String,
    val ssid: String,
    val frequencyMhz: Int?,
    val signalDbm: Int?,
    val channel: Int?,
    val wpsSupported: Boolean,
    val wpsVersion: String?,
    val wpsState: String?,
    val configMethods: String?,
    val manufacturer: String?,
    val modelName: String?,
    val modelNumber: String?,
    val deviceName: String?,
    val serialNumber: String?,
    val setupLocked: Boolean,
)

object ScanParser {
    private val bssRegex = Regex("^BSS ([0-9a-fA-F:]{17})")

    fun parse(output: String): List<ScannedNetwork> {
        val results = linkedMapOf<String, ScannedNetwork>()
        var builder: Builder? = null

        fun finish() {
            builder?.build()?.let { results[it.bssid] = it }
            builder = null
        }

        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            val bssMatch = bssRegex.find(line)
            if (bssMatch != null) {
                finish()
                builder = Builder(bssMatch.groupValues[1].lowercase())
                return@forEach
            }
            val current = builder ?: return@forEach
            current.consume(line)
        }
        finish()
        return results.values.toList()
    }

    private fun channelFromFrequency(freq: Int): Int? = when {
        freq in 2412..2484 -> (freq - 2407) / 5
        freq in 5000..5900 -> (freq - 5000) / 5
        freq in 5955..7115 -> (freq - 5950) / 5
        else -> null
    }

    private class Builder(private val bssid: String) {
        private var ssid: String? = null
        private var frequencyMhz: Int? = null
        private var signalDbm: Int? = null
        private var channel: Int? = null
        private var wpsPresent = false
        private var inWpsBlock = false
        private var wpsVersion: String? = null
        private var wpsState: String? = null
        private var configMethods: String? = null
        private var manufacturer: String? = null
        private var modelName: String? = null
        private var modelNumber: String? = null
        private var deviceName: String? = null
        private var serialNumber: String? = null
        private var setupLocked = false

        fun consume(line: String) {
            if (line.isEmpty()) return
            when {
                line.startsWith("SSID:") -> ssid = line.removePrefix("SSID:").trim()
                line.startsWith("freq:") -> frequencyMhz = line.removePrefix("freq:").trim().toIntOrNull()
                line.startsWith("signal:") -> {
                    signalDbm = line.removePrefix("signal:").trim()
                        .substringBefore(" dBm").trim().toDoubleOrNull()?.toInt()
                }
                line.startsWith("DS Parameter set: channel") -> {
                    channel = line.substringAfter("channel").trim().toIntOrNull()
                }
                line.startsWith("* primary channel:") && channel == null -> {
                    channel = line.substringAfter("primary channel:").trim().toIntOrNull()
                }
                line.startsWith("WPS:") -> {
                    wpsPresent = true
                    inWpsBlock = true
                    val inline = line.removePrefix("WPS:").trim().removePrefix("*").trim()
                    if (inline.isNotEmpty()) consumeWpsField(inline)
                }
                inWpsBlock && line.startsWith("*") -> consumeWpsField(line.removePrefix("*").trim())
                inWpsBlock -> inWpsBlock = false
            }
        }

        private fun consumeWpsField(field: String) {
            val key = field.substringBefore(":", "").trim().lowercase()
            val value = field.substringAfter(":", "").trim()
            if (key.isEmpty() || value.isEmpty()) return
            when (key) {
                "version" -> wpsVersion = value
                "wi-fi protected setup state" -> wpsState = value
                "ap setup locked" -> setupLocked = value.contains("1")
                "config methods" -> configMethods = value
                "manufacturer" -> manufacturer = value
                "model" -> modelName = value
                "model number" -> modelNumber = value
                "device name" -> deviceName = value
                "serial number" -> serialNumber = value
            }
        }

        fun build(): ScannedNetwork = ScannedNetwork(
            bssid = bssid,
            ssid = ssid.orEmpty().ifEmpty { "(hidden)" },
            frequencyMhz = frequencyMhz,
            signalDbm = signalDbm,
            channel = channel ?: frequencyMhz?.let(::channelFromFrequency),
            wpsSupported = wpsPresent,
            wpsVersion = wpsVersion,
            wpsState = wpsState,
            configMethods = configMethods,
            manufacturer = manufacturer,
            modelName = modelName,
            modelNumber = modelNumber,
            deviceName = deviceName,
            serialNumber = serialNumber,
            setupLocked = setupLocked,
        )
    }
}
