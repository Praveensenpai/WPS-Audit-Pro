package com.neko.wpsaudit.wps

import com.neko.wpsaudit.core.util.LockoutKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class PhysicalAttemptResult(
    val outcome: AttemptOutcome,
    val pixieData: PixieData?,
)

class WpsAttemptRunner(
    private val assets: WpsAssets,
    private val rootShell: RootShell,
    private val onLog: (auditId: Long, message: String, force: Boolean) -> Unit,
) {
    private val activeProcesses = ConcurrentHashMap<Long, Process>()

    fun killActiveProcess(auditId: Long) {
        activeProcesses[auditId]?.let { process ->
            runCatching { process.destroy() }
            runCatching { process.destroyForcibly() }
        }
    }

    suspend fun runWps(
        auditId: Long,
        bssid: String,
        pinArg: String,
        pinMode: String,
        pbc: Boolean,
        timeoutMs: Long,
        capturePixie: Boolean,
    ): PhysicalAttemptResult = coroutineScope {
        val script = assets.scriptPath(if (pbc) "pbc.sh" else "attempt.sh")
        val command = "sh ${shQuote(script)} ${shQuote(bssid)} ${shQuote(pinArg)} ${shQuote(pinMode)}"
        val parser = WpsAttemptLogParser()
        val process = try {
            ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            return@coroutineScope PhysicalAttemptResult(
                AttemptOutcome(
                    status = com.neko.wpsaudit.core.util.CandidateStatus.INTERRUPTED_UNKNOWN,
                    explanation = "Unable to launch the root WPS engine: ${e.message}",
                ),
                null,
            )
        }
        activeProcesses[auditId] = process
        var terminal: AttemptOutcome? = null
        var rejectionStopJob: Job? = null
        val reader = process.inputStream.bufferedReader()
        val timer = launch(Dispatchers.IO) {
            delay(timeoutMs)
            onLog(auditId, "Attempt timeout (${timeoutMs / 1000}s) reached; stopping supplicant.", true)
            runCatching { process.destroy() }
            runCatching { process.destroyForcibly() }
            cleanupSupplicant()
        }
        try {
            while (true) {
                val line = reader.readLine() ?: break
                if (WpsAttemptLogParser.isInterestingLogLine(line)) {
                    onLog(auditId, line.trim(), false)
                }
                val result = parser.consume(line)
                if (result != null) {
                    terminal = result
                    break
                }
                if (parser.rejectionObserved && rejectionStopJob == null) {
                    // Give supplicant a short window to emit a same-exchange
                    // lockout line before stopping a rejected attempt.
                    rejectionStopJob = launch(Dispatchers.IO) {
                        delay(REJECTION_GRACE_MS)
                        onLog(auditId, "PIN rejection observed; waiting briefly for any same-exchange lockout line before stopping supplicant.", true)
                        cleanupSupplicant()
                        runCatching { process.destroy() }
                    }
                }
            }
        } finally {
            timer.cancel()
            rejectionStopJob?.cancel()
            activeProcesses.remove(auditId, process)
            runCatching { process.destroy() }
            withContext(NonCancellable) { cleanupSupplicant() }
        }
        val outcome = terminal ?: parser.finishAfterTimeout()
        val pixie = if (capturePixie) parser.pixieData else null
        PhysicalAttemptResult(outcome = outcome, pixieData = pixie)
    }

    suspend fun runPixieOffline(auditId: Long, data: PixieData): String {
        val hexRegex = Regex("^[0-9a-fA-F]+$")
        val values = listOf(
            data.enrollleeNonce,
            data.ownPublicKey,
            data.peerPublicKey,
            data.authKey,
            data.eHash1,
            data.eHash2,
        )
        if (values.any { !hexRegex.matches(it) }) {
            onLog(auditId, "[pixiedust] refused: captured handshake fields were not clean hex data", true)
            return ""
        }
        val bin = assets.binPath("pixiedust")
        val command = buildString {
            append("export LD_LIBRARY_PATH=${shQuote(assets.binDirPath)}; ")
            append("${shQuote(bin)} --force")
            append(" --e-nonce ${shQuote(data.enrollleeNonce)}")
            append(" --pkr ${shQuote(data.ownPublicKey)}")
            append(" --pke ${shQuote(data.peerPublicKey)}")
            append(" --authkey ${shQuote(data.authKey)}")
            append(" --e-hash1 ${shQuote(data.eHash1)}")
            append(" --e-hash2 ${shQuote(data.eHash2)}")
            append(" 2>&1")
        }
        val result = rootShell.run(command, timeoutMs = 15_000L)
        result.output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line -> onLog(auditId, "[pixiedust] ${line.take(240)}", true) }
        if (result.timedOut) {
            onLog(auditId, "[pixiedust] offline run timed out", true)
        }
        return result.output
    }

    suspend fun cleanupSupplicant() {
        runCatching {
            rootShell.run("sh ${shQuote(assets.scriptPath("cleanup.sh"))}", timeoutMs = 4_000L)
        }
    }

    private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    companion object {
        private const val REJECTION_GRACE_MS = 1_500L
        val pbcTimeoutKind = LockoutKind.EXPLICIT
    }
}
