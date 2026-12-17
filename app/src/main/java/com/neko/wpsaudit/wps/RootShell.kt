package com.neko.wpsaudit.wps

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val output: String,
    val timedOut: Boolean = false,
) {
    val success: Boolean get() = exitCode == 0 && !timedOut
}

class RootShell {
    suspend fun run(command: String, timeoutMs: Long = 15_000L): ShellResult = withContext(Dispatchers.IO) {
        val process = try {
            ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            return@withContext ShellResult(-1, "Unable to start su: ${e.message}")
        }

        coroutineScope {
            val outputDeferred = async(Dispatchers.IO) {
                runCatching {
                    process.inputStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
            }
            val finished = withTimeoutOrNull(timeoutMs) {
                process.waitFor()
                true
            } ?: false
            if (!finished) {
                runCatching { process.destroy() }
                runCatching { process.waitFor(500, TimeUnit.MILLISECONDS) }
                runCatching { process.destroyForcibly() }
            }
            val output = withTimeoutOrNull(2_000) { outputDeferred.await() }.orEmpty()
            ShellResult(
                exitCode = if (finished) runCatching { process.exitValue() }.getOrDefault(-1) else -1,
                output = output,
                timedOut = !finished,
            )
        }
    }

    suspend fun isRootAvailable(): Boolean {
        val result = run("id")
        return result.success && result.output.contains("uid=0")
    }
}
