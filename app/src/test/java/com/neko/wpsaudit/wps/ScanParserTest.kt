package com.neko.wpsaudit.wps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanParserTest {
    @Test
    fun parsesInlineIwWpsFieldsAndRouterMetadata() {
        val output = """
            BSS b4:86:18:7f:65:a3(on wlan0)
            	TSF: 4902590547 usec (0d, 01:21:42)
            	freq: 2437
            	beacon interval: 100 TUs
            	capability: ESS Privacy ShortSlotTime (0x0411)
            	signal: -36.00 dBm
            	last seen: 0 ms ago
            	SSID: Excitel_Prashant_2.4
            	Supported rates: 1.0* 2.0* 5.5* 11.0* 6.0 9.0 12.0 18.0
            	DS Parameter set: channel 6
            	RSN:	 * Version: 1
            		 * Group cipher: TKIP
            		 * Pairwise ciphers: TKIP CCMP
            		 * Authentication suites: PSK
            	WPS:	 * Version: 1.0
            		 * Wi-Fi Protected Setup State: 2 (Configured)
            		 * Response Type: 3 (AP)
            		 * UUID: 63041253-1019-2006-1228-b486187f65a3
            		 * Manufacturer: Realtek Semiconductor Corp.
            		 * Model: RTL8671
            		 * Model Number: EV-2010-09-20
            		 * Serial Number: 123456789012347
            		 * Primary Device Type: 6-0050f204-1
            		 * Device name: EARTH-2022
            		 * Config methods: Display, PBC, Keypad
            		 * RF Bands: 0x3
            		 * Version2: 2.0
            	Extended capabilities:
            		 * Operating Mode Notification
            BSS 64:fb:92:af:18:a3(on wlan0)
            	freq: 2457
            	signal: -55.00 dBm
            	SSID: OpenNetwork
            	DS Parameter set: channel 10
            	ERP: <no flags>
        """.trimIndent()
        val networks = ScanParser.parse(output)
        assertEquals(2, networks.size)
        val target = networks.first()
        assertEquals("b4:86:18:7f:65:a3", target.bssid)
        assertEquals("Excitel_Prashant_2.4", target.ssid)
        assertEquals(2437, target.frequencyMhz)
        assertEquals(6, target.channel)
        assertEquals(-36, target.signalDbm)
        assertTrue(target.wpsSupported)
        assertEquals("1.0", target.wpsVersion)
        assertEquals("2 (Configured)", target.wpsState)
        assertEquals("Display, PBC, Keypad", target.configMethods)
        assertEquals("Realtek Semiconductor Corp.", target.manufacturer)
        assertEquals("RTL8671", target.modelName)
        assertEquals("EV-2010-09-20", target.modelNumber)
        assertEquals("123456789012347", target.serialNumber)
        assertEquals("EARTH-2022", target.deviceName)
        assertFalse(target.setupLocked)

        val open = networks[1]
        assertEquals("64:fb:92:af:18:a3", open.bssid)
        assertEquals("OpenNetwork", open.ssid)
        assertEquals(2457, open.frequencyMhz)
        assertEquals(10, open.channel)
        assertEquals(-55, open.signalDbm)
        assertFalse(open.wpsSupported)
        assertNull(open.wpsVersion)
        assertNull(open.configMethods)
    }

    @Test
    fun parsesBlockStyleWpsAndSetupLockedFlag() {
        val output = """
            BSS 11:22:33:44:55:66(on wlan0)
            	freq: 5180
            	signal: -61.40 dBm
            	SSID: Locked Router
            	WPS:
            		 * Version: 2.0
            		 * Wi-Fi Protected Setup State: 2 (Configured)
            		 * AP Setup Locked: 0x1
            		 * Config methods: Label, Display
            	WPS:	 * Manufacturer: ExampleVendor
            		 * Model: Model X
        """.trimIndent()
        val networks = ScanParser.parse(output)
        assertEquals(1, networks.size)
        val network = networks.single()
        assertEquals(5180, network.frequencyMhz)
        // 5180 MHz corresponds to channel 36.
        assertEquals(36, network.channel)
        assertTrue(network.wpsSupported)
        assertEquals("2.0", network.wpsVersion)
        assertTrue(network.setupLocked)
        assertEquals("ExampleVendor", network.manufacturer)
        assertEquals("Model X", network.modelName)
    }

    @Test
    fun hiddenSsidFallsBackToPlaceholderAndAssembledOutputIsAccepted() {
        val output = """
            BSS AA:BB:CC:DD:EE:FF(on wlan0)
            	freq: 2412
            	signal: -70.00 dBm
            	SSID: 
            	DS Parameter set: channel 1
            	WPS:	 * Version: 1.0
            		 * Wi-Fi Protected Setup State: 1 (Not Configured)
        """.trimIndent()
        val network = ScanParser.parse(output).single()
        assertEquals("(hidden)", network.ssid)
        assertTrue(network.wpsSupported)
        assertEquals("1 (Not Configured)", network.wpsState)
        assertFalse(network.setupLocked)
    }

    @Test
    fun emptyOutputProducesNoNetworks() {
        assertTrue(ScanParser.parse("").isEmpty())
        assertTrue(ScanParser.parse("command failed\nno results").isEmpty())
    }
}
