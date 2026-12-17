package com.neko.wpsaudit.wps

import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.LockoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WpsAttemptLogParserTest {
    @Test
    fun successWithNetworkKeyHexdumpRecoversPassphrase() {
        val parser = WpsAttemptLogParser()
        val lines = listOf(
            "WPS: Enrollee Nonce - hexdump(len=16): 00 11 22 33 44 55 66 77 88 99 aa bb cc dd ee ff",
            "WPS: Network Key - hexdump(len=10): 43 68 61 6e 40 31 32 23 33 34",
        )
        var outcome: AttemptOutcome? = null
        lines.forEach { line -> outcome = parser.consume(line) ?: outcome }
        assertNotNull(outcome)
        assertEquals(CandidateStatus.SUCCESS, outcome!!.status)
        assertEquals("Chan@12#34", outcome!!.passphrase)
        assertEquals("0", outcome!!.configError)
        assertTrue(outcome!!.explanation.contains("Network Key parsed"))
    }

    @Test
    fun successFallbackFromWpsFailMsg11WithoutKey() {
        val parser = WpsAttemptLogParser()
        val outcome = parser.consume("WPS-FAIL msg=11 config_error=0 reason=0 (Success)")
        assertNotNull(outcome)
        assertEquals(CandidateStatus.SUCCESS, outcome!!.status)
        assertNull(outcome!!.passphrase)
        assertTrue(outcome!!.explanation.contains("msg=11"))
    }

    @Test
    fun nonPrintableNetworkKeyFallsBackToHexString() {
        val parser = WpsAttemptLogParser()
        val outcome = parser.consume("WPS: Network Key - hexdump(len=3): 00 01 ff")
        assertNotNull(outcome)
        assertEquals(CandidateStatus.SUCCESS, outcome!!.status)
        assertEquals("0001ff", outcome!!.passphrase)
    }

    @Test
    fun rejectionIsDeferredAndProducesFailedAtFinish() {
        val parser = WpsAttemptLogParser()
        val immediate = parser.consume("WPS-FAIL msg=8 config_error=18 reason=0 (PIN mismatch)")
        assertNull("Rejection must wait briefly for a possible same-exchange lockout line", immediate)
        assertTrue(parser.rejectionObserved)
        val outcome = parser.finishAfterTimeout()
        assertEquals(CandidateStatus.FAILED, outcome.status)
        assertEquals("18", outcome.configError)
        assertEquals("8", outcome.wpsMessage)
        assertFalse(outcome.timedOut)
        assertTrue(outcome.explanation.contains("rejected the PIN"))
    }

    @Test
    fun crcRejectionProducesFailed() {
        val parser = WpsAttemptLogParser()
        assertNull(parser.consume("WPS-FAIL msg=7 config_error=2 reason=0 (Decryption CRC failure)"))
        val outcome = parser.finishAfterTimeout()
        assertEquals(CandidateStatus.FAILED, outcome.status)
        assertEquals("2", outcome.configError)
    }

    @Test
    fun rejectionFollowedByLockoutLineIsFailedLockout() {
        val parser = WpsAttemptLogParser()
        assertNull(parser.consume("WPS-FAIL msg=8 config_error=18 reason=0 (PIN mismatch)"))
        val outcome = parser.consume("WPS-AP-SETUP-LOCKED ")
        assertNotNull(outcome)
        assertEquals(CandidateStatus.FAILED_LOCKOUT, outcome!!.status)
        assertEquals(LockoutKind.EXPLICIT, outcome!!.lockoutKind)
        assertEquals("15", outcome!!.configError)
        assertEquals("8", outcome!!.wpsMessage)
        assertTrue(outcome!!.explanation.contains("rejected first"))
        assertTrue(outcome!!.explanation.contains("never retried automatically"))
    }

    @Test
    fun rejectionFollowedBySupplicantSetupLockedMessageIsFailedLockout() {
        val parser = WpsAttemptLogParser()
        assertNull(parser.consume("WPS-FAIL msg=8 config_error=18"))
        val outcome = parser.consume("WPS: AP Setup is locked - refuse registration of a new Registrar")
        assertNotNull(outcome)
        assertEquals(CandidateStatus.FAILED_LOCKOUT, outcome!!.status)
        assertEquals(LockoutKind.EXPLICIT, outcome!!.lockoutKind)
    }

    @Test
    fun lockoutBeforeEvaluationIsUnverifiedInterrupted() {
        val parser = WpsAttemptLogParser()
        val outcome = parser.consume("WPS-AP-SETUP-LOCKED ")
        assertNotNull(outcome)
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED, outcome!!.status)
        assertEquals(LockoutKind.EXPLICIT, outcome!!.lockoutKind)
        assertEquals("15", outcome!!.configError)
        assertTrue(outcome!!.explanation.contains("before this PIN could be verified"))
        assertTrue(outcome!!.explanation.contains("explicitly requeued"))
        // Repeated lockout lines do not change the outcome.
        assertNull(parser.consume("WPS-AP-SETUP-LOCKED "))
        val finished = parser.finishAfterTimeout()
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED, finished.status)
        assertEquals(LockoutKind.EXPLICIT, finished.lockoutKind)
    }

    @Test
    fun wpsFailConfigError15IsExplicitLockout() {
        val parser = WpsAttemptLogParser()
        val outcome = parser.consume("WPS-FAIL msg=8 config_error=15 reason=0 (AP setup locked)")
        assertNotNull(outcome)
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED, outcome!!.status)
        assertEquals(LockoutKind.EXPLICIT, outcome!!.lockoutKind)
        assertTrue(outcome!!.explanation.contains("config_error=15"))
    }

    @Test
    fun noResponseTimeoutIsUnverifiedInterruptedWithTimeoutFlag() {
        val parser = WpsAttemptLogParser()
        assertNull(parser.consume("WPS: something unrelated"))
        val outcome = parser.finishAfterTimeout()
        assertEquals(CandidateStatus.UNVERIFIED_INTERRUPTED, outcome.status)
        assertTrue(outcome.timedOut)
        assertNull(outcome.lockoutKind)
        assertNull(outcome.configError)
        assertTrue(outcome.explanation.contains("timeout"))
    }

    @Test
    fun unsupportedAndOverlapLinesMapToUnsupported() {
        val unsupported = WpsAttemptLogParser()
        val fatal = unsupported.consume("WPS: Enrollee does not support WPS")
        assertNotNull(fatal)
        assertEquals(CandidateStatus.UNSUPPORTED, fatal!!.status)
        assertTrue(fatal!!.fatalUnsupported)

        val overlap = WpsAttemptLogParser()
        val busy = overlap.consume("WPS-OVERLAP-DETECTED PBC session overlap")
        assertNotNull(busy)
        assertEquals(CandidateStatus.UNSUPPORTED, busy!!.status)
        assertFalse(busy!!.fatalUnsupported)
        assertTrue(busy!!.explanation.contains("overlap"))
    }

    @Test
    fun capturesPixieHandshakeHexDumps() {
        val parser = WpsAttemptLogParser()
        val lines = listOf(
            "WPS: Enrollee Nonce - hexdump(len=16): 00112233445566778899aabbccddeeff",
            "WPS: DH own Public Key - hexdump(len=4): 0a 0b 0c 0d",
            "WPS: DH peer Public Key - hexdump(len=4): 1a 1b 1c 1d",
            "WPS: AuthKey - hexdump(len=4): aa bb cc dd",
            "WPS: E-Hash1 - hexdump(len=4): 01 02 03 04",
            "WPS: E-Hash2 - hexdump(len=4): 05 06 07 08",
        )
        lines.forEach { parser.consume(it) }
        val data = parser.pixieData
        assertNotNull(data)
        assertEquals("00112233445566778899aabbccddeeff", data!!.enrollleeNonce)
        assertEquals("0a0b0c0d", data!!.ownPublicKey)
        assertEquals("1a1b1c1d", data!!.peerPublicKey)
        assertEquals("aabbccdd", data!!.authKey)
        assertEquals("01020304", data!!.eHash1)
        assertEquals("05060708", data!!.eHash2)
    }

    @Test
    fun pixieDataIsNullUntilAllFieldsCaptured() {
        val parser = WpsAttemptLogParser()
        parser.consume("WPS: Enrollee Nonce - hexdump(len=16): 00112233445566778899aabbccddeeff")
        assertNull(parser.pixieData)
    }

    @Test
    fun pixieOutputParserAcceptsOnlyChecksumValidPins() {
        val output = """
            [+] WPS pin not found
            [!] WPS pin: '12345678'
            [*] WPS pin: '12345670'
        """.trimIndent()
        assertEquals("12345670", PixieOutputParser.parsePin(output))
        assertNull(PixieOutputParser.parsePin("No PIN recovered"))
    }

    @Test
    fun interestingLogLineFilterKeepsProtocolLines() {
        assertTrue(WpsAttemptLogParser.isInterestingLogLine("WPS-FAIL msg=8 config_error=18"))
        assertTrue(WpsAttemptLogParser.isInterestingLogLine("WPS: Network Key - hexdump(len=10): 43 68"))
        assertTrue(WpsAttemptLogParser.isInterestingLogLine("WPS-CRED-RECEIVED"))
        assertFalse(WpsAttemptLogParser.isInterestingLogLine("nl80211: Received scan results"))
    }
}
