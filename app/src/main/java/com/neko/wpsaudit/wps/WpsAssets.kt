package com.neko.wpsaudit.wps

import android.content.Context
import java.io.File

/**
 * Extracts the bundled wpa_supplicant engine binaries, libraries and generated
 * shell scripts into the app's private files directory.
 */
class WpsAssets(private val context: Context) {
    private val binDir: File by lazy { File(context.filesDir, "wpsbin") }
    private val scriptDir: File by lazy { File(context.filesDir, "scripts") }

    val wpaSupplicant: File get() = File(binDir, "wpa_supplicant")
    val wpaCli: File get() = File(binDir, "wpa_cli_n")
    val iw: File get() = File(binDir, "iw")
    val pixieDust: File get() = File(binDir, "pixiedust")
    val wpsCtrl: File get() = File(binDir, "wps_ctrl")

    @Synchronized
    fun ensureExtracted(): Unit {
        binDir.mkdirs()
        scriptDir.mkdirs()
        for (name in ASSETS) {
            val dest = File(binDir, name)
            val shouldCopy = !dest.exists() || dest.length() == 0L ||
                (name.endsWith(".conf")) ||
                (name in EXECUTABLES && !dest.canExecute())
            if (!shouldCopy && name !in EXECUTABLES) continue
            if (shouldCopy || dest.length() == 0L) {
                context.assets.open("wpsbin/$name").use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
            }
            dest.setReadable(true, false)
            if (name in EXECUTABLES) {
                dest.setExecutable(true, false)
            }
        }
        writeScript("scan.sh", scanScript(), executable = true)
        writeScript("attempt.sh", attemptScript(pbc = false), executable = true)
        writeScript("pbc.sh", attemptScript(pbc = true), executable = true)
        writeScript("cleanup.sh", cleanupScript(), executable = true)
    }

    fun scriptPath(name: String): String = File(scriptDir, name).absolutePath

    fun binPath(name: String): String = File(binDir, name).absolutePath

    val binDirPath: String get() = binDir.absolutePath

    private fun writeScript(name: String, body: String, executable: Boolean) {
        val file = File(scriptDir, name)
        file.writeText(body)
        file.setReadable(true, false)
        if (executable) file.setExecutable(true, false)
    }

    private fun scanScript(): String = """
        #!/system/bin/sh
        export LD_LIBRARY_PATH="${binDir.absolutePath}"
        exec "${iw.absolutePath}" dev wlan0 scan 2>&1
    """.trimIndent() + "\n"

    private fun cleanupScript(): String = """
        #!/system/bin/sh
        pkill -f "${wpaSupplicant.absolutePath}" 2>/dev/null
        exit 0
    """.trimIndent() + "\n"

    private fun attemptScript(pbc: Boolean): String {
        val bin = binDir.absolutePath
        val trigger = if (pbc) {
            "\"$bin/wps_ctrl\" \"\$SOCK\" WPS_PBC \"\$BSSID\""
        } else {
            """
            if [ "${'$'}PIN_MODE" = "NULL" ]; then
              "$bin/wps_ctrl" "${'$'}SOCK" WPS_REG "${'$'}BSSID"
            else
              "$bin/wps_ctrl" "${'$'}SOCK" WPS_REG "${'$'}BSSID" "${'$'}PIN"
            fi
            """.trimIndent()
        }
        val maxWait = if (pbc) 70 else 16
        return """
            #!/system/bin/sh
            BSSID="${'$'}1"
            PIN="${'$'}2"
            PIN_MODE="${'$'}3"
            BIN="$bin"
            SOCKDIR="/data/vendor/wifi/wpa/wpswpatester"
            SOCK="${'$'}SOCKDIR/wlan0"
            export LD_LIBRARY_PATH="${'$'}BIN"
            WPA_PID=""
            cleanup() {
              if [ -n "${'$'}WPA_PID" ]; then
                kill "${'$'}WPA_PID" 2>/dev/null
                wait "${'$'}WPA_PID" 2>/dev/null
              fi
            }
            trap cleanup EXIT INT TERM HUP
            pkill -f "${'$'}BIN/wpa_supplicant" 2>/dev/null
            mkdir -p "${'$'}SOCKDIR"
            rm -f "${'$'}SOCK"
            "${'$'}BIN/wpa_supplicant" -d -Dnl80211,wext,hostapd,wired -i wlan0 -c"${'$'}BIN/wpa_supplicant.conf" -K -O"${'$'}SOCKDIR/" 2>&1 &
            WPA_PID=${'$'}!
            n=0
            while [ ! -S "${'$'}SOCK" ] && [ "${'$'}n" -lt 6 ]; do
              sleep 1
              n=${'$'}((n+1))
            done
            if [ ! -S "${'$'}SOCK" ]; then
              echo "WPS_ENGINE_ERROR socket_not_ready"
              exit 3
            fi
            echo "WPS_ENGINE_READY bssid=${'$'}BSSID"
            $trigger
            i=0
            while kill -0 "${'$'}WPA_PID" 2>/dev/null && [ "${'$'}i" -lt $maxWait ]; do
              sleep 1
              i=${'$'}((i+1))
            done
            cleanup
            WPA_PID=""
            echo "WPS_ENGINE_TIMEOUT"
            exit 0
        """.trimIndent() + "\n"
    }

    private companion object {
        val ASSETS = listOf(
            "wpa_supplicant",
            "wpa_cli_n",
            "iw",
            "pixiedust",
            "wps_ctrl",
            "libcrypto.so.3",
            "libssl.so.3",
            "libnl-3.so",
            "libnl-genl-3.so",
            "libnl-route-3.so",
            "wpa_supplicant.conf",
        )
        val EXECUTABLES = setOf("wpa_supplicant", "wpa_cli_n", "iw", "pixiedust", "wps_ctrl")
    }
}
