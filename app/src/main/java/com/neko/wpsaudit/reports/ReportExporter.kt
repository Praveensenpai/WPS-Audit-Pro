package com.neko.wpsaudit.reports

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.core.util.toCandidateStatus
import com.neko.wpsaudit.data.db.AuditWithDetails
import com.neko.wpsaudit.data.db.CandidateEntity
import com.neko.wpsaudit.data.db.RouterEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ExportFormat(val extension: String, val mimeType: String) {
    HTML("html", "text/html"),
    JSON("json", "application/json"),
}

data class ExportResult(
    val file: File,
    val format: ExportFormat,
)

class ReportExporter(private val context: Context) {
    private val reportsDir: File by lazy {
        File(context.filesDir, "reports").also { it.mkdirs() }
    }

    fun export(
        details: AuditWithDetails,
        router: RouterEntity?,
        format: ExportFormat,
        includePassphrase: Boolean,
        passphrase: String?,
        now: Long = System.currentTimeMillis(),
    ): ExportResult {
        reportsDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
        val safeSsid = details.audit.ssid
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifEmpty { "network" }
            .take(32)
        val file = File(reportsDir, "wps-audit-${details.audit.id}-$safeSsid-$stamp.${format.extension}")
        val content = when (format) {
            ExportFormat.HTML -> renderHtml(details, router, includePassphrase, passphrase, now)
            ExportFormat.JSON -> renderJson(details, router, includePassphrase, passphrase, now)
        }
        file.writeText(content)
        // Keep only a bounded number of generated reports to avoid unbounded storage growth.
        reportsDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(20)
            ?.forEach { runCatching { it.delete() } }
        return ExportResult(file = file, format = format)
    }

    fun clearAllReports() {
        reportsDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun share(result: ExportResult) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            result.file,
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = result.format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "WPS Audit report #${result.file.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Share audit report").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun renderJson(
        details: AuditWithDetails,
        router: RouterEntity?,
        includePassphrase: Boolean,
        passphrase: String?,
        now: Long,
    ): String {
        val audit = details.audit
        val root: JsonObject = buildJsonObject {
            put("reportType", "wps-authorized-audit")
            put("schemaVersion", 1)
            put("generatedAtMs", now)
            put("generatedAt", TimeFormat.formatDateTime(now))
            put("notice", "Authorized WPS audit. No keyspace enumeration, unrestricted brute force, credential extraction, or lockout evasion was performed.")
            putJsonObject("attestation") {
                put("accepted", audit.attestationAccepted)
                put("statement", audit.attestationStatement)
                put("attestedAtMs", audit.attestationAtMs)
                put("attestedAt", TimeFormat.formatDateTime(audit.attestationAtMs))
            }
            putJsonObject("router") {
                put("bssid", audit.bssid)
                put("ssid", audit.ssid)
                router?.let { r ->
                    put("frequencyMhz", r.frequencyMhz)
                    put("channel", r.channel)
                    put("signalDbm", r.signalDbm)
                    put("wpsSupported", r.wpsSupported)
                    put("wpsVersion", r.wpsVersion)
                    put("wpsState", r.wpsState)
                    put("configMethods", r.configMethods)
                    put("manufacturer", r.manufacturer)
                    put("modelName", r.modelName)
                    put("modelNumber", r.modelNumber)
                    put("deviceName", r.deviceName)
                    put("serialNumber", r.serialNumber)
                    put("cooldownSeconds", r.cooldownSeconds)
                }
            }
            putJsonObject("audit") {
                put("id", audit.id)
                put("state", audit.state)
                put("stateLabel", audit.state.toAuditState().name)
                put("explanation", audit.stateExplanation)
                put("methods", audit.methodsCsv)
                put("createdAtMs", audit.createdAtMs)
                put("createdAt", TimeFormat.formatDateTime(audit.createdAtMs))
                put("startedAtMs", audit.startedAtMs)
                put("startedAt", TimeFormat.formatDateTime(audit.startedAtMs))
                put("finishedAtMs", audit.finishedAtMs)
                put("finishedAt", TimeFormat.formatDateTime(audit.finishedAtMs))
                put("totalCandidates", audit.totalCandidates)
                put("finishedCandidates", audit.finishedCandidates)
                put("physicalAttempts", audit.physicalAttempts)
                put("consecutiveTimeouts", audit.consecutiveTimeouts)
                put("stopReason", audit.stopReason)
                put("lockoutKind", audit.lockoutKind)
                put("cooldownUntilMs", audit.cooldownUntilMs)
                put("cooldownUntil", TimeFormat.formatDateTime(audit.cooldownUntilMs))
                put("successPin", audit.successPin)
                put("successMethod", audit.successMethod)
                put("successLabel", audit.successLabel)
                put("successAtMs", audit.successAtMs)
                if (includePassphrase) {
                    put("recoveredPassphrase", passphrase)
                    put("passphraseExportOptIn", true)
                } else {
                    put("recoveredPassphrase", null as String?)
                    put("passphraseExportOptIn", false)
                    put("passphraseOmittedReason", "Excluded by default; explicit opt-in was not selected.")
                }
            }
            putJsonArray("candidates") {
                details.candidates.sortedBy { it.orderIndex }.forEach { c ->
                    add(buildJsonObject {
                        put("id", c.id)
                        put("orderIndex", c.orderIndex)
                        put("method", c.method)
                        put("label", c.label)
                        put("pin", c.pin)
                        put("priority", c.priority)
                        put("previouslySucceeded", c.previouslySucceeded)
                        put("status", c.status)
                        put("statusLabel", c.status.toCandidateStatus().name)
                        put("explanation", c.explanation)
                        put("wasPhysicalAttempt", c.wasPhysicalAttempt)
                        put("startedAtMs", c.startedAtMs)
                        put("startedAt", TimeFormat.formatDateTime(c.startedAtMs))
                        put("finishedAtMs", c.finishedAtMs)
                        put("finishedAt", TimeFormat.formatDateTime(c.finishedAtMs))
                        put("wpsMessage", c.wpsMessage)
                        put("configError", c.configError)
                    })
                }
            }
            putJsonArray("lockoutEvents") {
                details.lockoutEvents.sortedBy { it.detectedAtMs }.forEach { e ->
                    add(buildJsonObject {
                        put("id", e.id)
                        put("kind", e.kind)
                        put("detectedAtMs", e.detectedAtMs)
                        put("detectedAt", TimeFormat.formatDateTime(e.detectedAtMs))
                        put("cooldownSeconds", e.cooldownSeconds)
                        put("cooldownUntilMs", e.cooldownUntilMs)
                        put("cooldownUntil", TimeFormat.formatDateTime(e.cooldownUntilMs))
                        put("sourcePin", e.sourcePin)
                        put("sourceMethod", e.sourceMethod)
                        put("explanation", e.explanation)
                    })
                }
            }
        }
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), root)
    }

    private fun renderHtml(
        details: AuditWithDetails,
        router: RouterEntity?,
        includePassphrase: Boolean,
        passphrase: String?,
        now: Long,
    ): String {
        val audit = details.audit
        val candidates = details.candidates.sortedBy { it.orderIndex }
        val lockouts = details.lockoutEvents.sortedBy { it.detectedAtMs }
        val sb = StringBuilder()
        sb.append(
            """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>WPS Audit report #${audit.id}</title>
            <style>
            :root { color-scheme: light; }
            body { font-family: -apple-system, Roboto, Segoe UI, sans-serif; margin: 0; padding: 28px; background: #f4f7f9; color: #10212b; line-height: 1.45; }
            main { max-width: 980px; margin: 0 auto; }
            header { background: linear-gradient(135deg, #06222b, #0b4a4b); color: #f3fffb; padding: 24px 28px; border-radius: 18px; }
            header h1 { margin: 0 0 6px; font-size: 24px; }
            header p { margin: 0; opacity: .82; }
            section { background: #ffffff; border: 1px solid #d9e5e8; border-radius: 16px; padding: 20px 22px; margin-top: 18px; }
            h2 { font-size: 16px; margin: 0 0 12px; color: #0b4a4b; text-transform: uppercase; letter-spacing: .06em; }
            .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px 20px; }
            .field .k { font-size: 11px; text-transform: uppercase; letter-spacing: .06em; color: #5b7078; }
            .field .v { font-weight: 600; word-break: break-word; }
            .pill { display: inline-block; border-radius: 999px; padding: 3px 10px; font-size: 12px; font-weight: 700; background: #dff5ef; color: #075e54; }
            .pill.failed, .pill.lockout { background: #fde6e6; color: #9b1c1c; }
            .pill.pending { background: #e7edf1; color: #3f5660; }
            .pill.skipped { background: #fff2d9; color: #7a4a00; }
            .success-box { background: #e8fbf4; border: 1px solid #85dcc4; border-radius: 14px; padding: 16px; }
            .secret { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 16px; background: #082029; color: #7cf5d2; padding: 10px 12px; border-radius: 10px; display: inline-block; margin-top: 4px; }
            table { width: 100%; border-collapse: collapse; font-size: 13px; }
            th { text-align: left; color: #5b7078; font-size: 11px; text-transform: uppercase; letter-spacing: .05em; padding: 8px 6px; border-bottom: 1px solid #d9e5e8; }
            td { padding: 9px 6px; border-bottom: 1px solid #edf3f4; vertical-align: top; }
            td.mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
            .muted { color: #5b7078; font-size: 12px; }
            @media print { body { background: #fff; padding: 0; } section, header { break-inside: avoid; } }
            </style></head><body><main>
            <header><h1>Authorized WPS Audit Report</h1>
            <p>Audit #${audit.id} · ${esc(audit.ssid)} · ${esc(audit.bssid)} · generated ${esc(TimeFormat.formatDateTime(now))}</p></header>
            """.trimIndent(),
        )
        sb.append("<section><h2>Authorization attestation</h2>")
        sb.append("<div class=\"grid\">")
        sb.append(field("Accepted", if (audit.attestationAccepted) "Yes" else "No"))
        sb.append(field("Attested at", TimeFormat.formatDateTime(audit.attestationAtMs)))
        sb.append(field("Statement", audit.attestationStatement))
        sb.append("</div>")
        sb.append("<p class=\"muted\">Authorized networks only. This report documents finite candidate attempts without keyspace enumeration, unrestricted brute force, credential extraction, or lockout evasion.</p></section>")

        sb.append("<section><h2>Router</h2><div class=\"grid\">")
        sb.append(field("SSID", audit.ssid))
        sb.append(field("BSSID", audit.bssid))
        sb.append(field("Channel / frequency", "${router?.channel ?: "—"} / ${router?.frequencyMhz?.let { "$it MHz" } ?: "—"}"))
        sb.append(field("Signal", router?.signalDbm?.let { "$it dBm" } ?: "—"))
        sb.append(field("WPS", "${router?.wpsVersion ?: "—"} · ${router?.wpsState ?: "—"}"))
        sb.append(field("Config methods", router?.configMethods ?: "—"))
        sb.append(field("Manufacturer / model", listOfNotNull(router?.manufacturer, router?.modelName, router?.modelNumber).joinToString(" · ").ifEmpty { "—" }))
        sb.append(field("Device name", router?.deviceName ?: "—"))
        sb.append(field("Cooldown setting", "${router?.cooldownSeconds ?: "—"} seconds"))
        sb.append("</div></section>")

        sb.append("<section><h2>Audit outcome</h2><div class=\"grid\">")
        sb.append(field("State", audit.state))
        sb.append(field("Created", TimeFormat.formatDateTime(audit.createdAtMs)))
        sb.append(field("Started", TimeFormat.formatDateTime(audit.startedAtMs)))
        sb.append(field("Finished", TimeFormat.formatDateTime(audit.finishedAtMs)))
        sb.append(field("Physical attempts", audit.physicalAttempts.toString()))
        sb.append(field("Candidates finished", "${audit.finishedCandidates} of ${audit.totalCandidates} (${candidates.size} recorded)"))
        sb.append(field("Methods selected", audit.methodsCsv))
        sb.append(field("Stop reason", audit.stopReason ?: "—"))
        sb.append("</div>")
        audit.stateExplanation?.takeIf { it.isNotBlank() }?.let { explanation ->
            sb.append("<p>${esc(explanation)}</p>")
        }
        sb.append("</section>")

        if (audit.state == "SUCCESS") {
            sb.append("<section><h2>Recovered credentials</h2><div class=\"success-box\"><div class=\"grid\">")
            sb.append(field("Matched WPS PIN / configuration", audit.successPin ?: "—"))
            sb.append(field("Method", audit.successLabel ?: audit.successMethod ?: "—"))
            sb.append(field("Completed", TimeFormat.formatDateTime(audit.successAtMs ?: audit.finishedAtMs)))
            sb.append("</div>")
            if (includePassphrase && passphrase != null) {
                sb.append("<div class=\"field\" style=\"margin-top:12px\"><div class=\"k\">Recovered Wi-Fi passphrase (explicit export opt-in)</div><div class=\"secret\">${esc(passphrase)}</div></div>")
            } else {
                sb.append("<p class=\"muted\">Recovered Wi-Fi passphrase omitted from this export. Passphrases are held in memory only and are included only on explicit opt-in while still available in the current app session.</p>")
            }
            sb.append("</div></section>")
        }

        sb.append("<section><h2>Candidate schedule and attempt history</h2>")
        sb.append("<table><thead><tr><th>#</th><th>Method / label</th><th>PIN / config</th><th>Status</th><th>Started</th><th>Finished</th><th>Explanation</th></tr></thead><tbody>")
        candidates.forEach { c ->
            sb.append("<tr>")
            sb.append("<td>${c.orderIndex + 1}</td>")
            sb.append("<td>${esc(c.method)}<br><span class=\"muted\">${esc(c.label)}${if (c.previouslySucceeded) " · previously successful" else ""}</span></td>")
            sb.append("<td class=\"mono\">${esc(c.pin)}</td>")
            sb.append("<td>${statusPill(c)}</td>")
            sb.append("<td>${esc(TimeFormat.formatDateTime(c.startedAtMs))}</td>")
            sb.append("<td>${esc(TimeFormat.formatDateTime(c.finishedAtMs))}</td>")
            sb.append("<td>${esc(c.explanation ?: "")}${if (c.wpsMessage != null || c.configError != null) "<br><span class=\"muted\">msg=${esc(c.wpsMessage ?: "?")} config_error=${esc(c.configError ?: "?")}</span>" else ""}</td>")
            sb.append("</tr>")
        }
        sb.append("</tbody></table>")
        sb.append("<p class=\"muted\">Skipped candidates were never sent to the router. Known failures are never repeated automatically.</p></section>")

        sb.append("<section><h2>Lockout events</h2>")
        if (lockouts.isEmpty()) {
            sb.append("<p class=\"muted\">No lockout events recorded for this audit.</p>")
        } else {
            sb.append("<table><thead><tr><th>Detected</th><th>Kind</th><th>Cooldown</th><th>Cooldown until</th><th>Source</th><th>Explanation</th></tr></thead><tbody>")
            lockouts.forEach { e ->
                sb.append("<tr><td>${esc(TimeFormat.formatDateTime(e.detectedAtMs))}</td><td>${esc(e.kind)}</td><td>${e.cooldownSeconds}s</td><td>${esc(TimeFormat.formatDateTime(e.cooldownUntilMs))}</td><td class=\"mono\">${esc(e.sourcePin ?: "—")}${if (e.sourceMethod != null) "<br><span class=\"muted\">${esc(e.sourceMethod)}</span>" else ""}</td><td>${esc(e.explanation)}</td></tr>")
            }
            sb.append("</tbody></table>")
        }
        sb.append("</section>")
        sb.append("<p class=\"muted\">Generated locally by WPS Audit on ${esc(TimeFormat.formatDateTime(now))}. Passphrase persistence: disabled by default.</p>")
        sb.append("</main></body></html>")
        return sb.toString()
    }

    private fun field(key: String, value: String): String =
        "<div class=\"field\"><div class=\"k\">${esc(key)}</div><div class=\"v\">${esc(value)}</div></div>"

    private fun statusPill(c: CandidateEntity): String {
        val status = c.status.toCandidateStatus()
        val cls = when (status) {
            CandidateStatus.FAILED, CandidateStatus.FAILED_LOCKOUT -> "failed"
            CandidateStatus.SKIPPED_KNOWN_FAILURE, CandidateStatus.UNSUPPORTED -> "skipped"
            CandidateStatus.PENDING, CandidateStatus.IN_FLIGHT, CandidateStatus.CANCELLED -> "pending"
            else -> ""
        }
        return "<span class=\"pill $cls\">${esc(status.name)}</span>"
    }

    private fun esc(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
