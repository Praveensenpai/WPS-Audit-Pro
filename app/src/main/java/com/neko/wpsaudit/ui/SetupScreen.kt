package com.neko.wpsaudit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.CandidateMethod
import com.neko.wpsaudit.core.util.CandidatePlanner
import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.PinUtils
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.ui.components.AppTopBar
import com.neko.wpsaudit.ui.components.AuditStatePill
import com.neko.wpsaudit.ui.components.CandidateStatusPill
import com.neko.wpsaudit.ui.components.InfoBanner
import com.neko.wpsaudit.ui.components.KeyValueRow
import com.neko.wpsaudit.ui.components.SectionCard
import com.neko.wpsaudit.ui.components.StatusPill
import com.neko.wpsaudit.ui.components.ToggleRow

@Composable
fun SetupScreen(
    container: AppContainer,
    bssid: String,
    onBack: () -> Unit,
    onOpenAudit: (Long) -> Unit,
    onStartBruteForce: (String) -> Unit,
) {
    val viewModel: SetupViewModel = viewModel(
        key = "setup-$bssid",
        factory = WpsViewModelFactory(container, bssid = bssid),
    )
    val router by viewModel.router.collectAsStateWithLifecycle()
    val resumable by viewModel.resumableAudit.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val nowMs by viewModel.nowMs.collectAsStateWithLifecycle()
    val starting by viewModel.starting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var showCooldownDialog by remember { mutableStateOf(false) }

    val derivedPins = remember(bssid) { PinUtils.deriveBssidPins(bssid) }
    val importedResult = form.importedResult
    val pendingCount = plan.count { it.status == CandidateStatus.PENDING }
    val skippedCount = plan.count { it.status != CandidateStatus.PENDING }
    val pbcAdvertised = router?.let(CandidatePlanner::advertisesPbc) == true
    val routerCooldownUntil = router?.lockoutUntilMs?.takeIf { it > nowMs }
    val resumableState = resumable?.state?.toAuditState()
    val canStart = !starting &&
        router?.wpsSupported == true &&
        form.attestationAccepted &&
        (form.includeBruteForce || (!form.manualPinInvalid && pendingCount > 0)) &&
        resumable == null &&
        routerCooldownUntil == null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "Audit setup",
                subtitle = router?.ssid ?: bssid,
                onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (message != null) {
                item {
                    InfoBanner(
                        title = "Notice",
                        body = message.orEmpty(),
                        icon = if (message.orEmpty().contains("saved", ignoreCase = true) ||
                            message.orEmpty().contains("Resuming", ignoreCase = true)
                        ) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        action = {
                            TextButton(onClick = { viewModel.clearMessage() }) { Text("Dismiss") }
                        },
                    )
                }
            }

            item {
                SectionCard(title = "Target network", icon = Icons.Rounded.Security) {
                    if (router == null) {
                        InfoBanner(
                            title = "Router unavailable",
                            body = "Router details are unavailable. Scan again before auditing.",
                            icon = Icons.Rounded.ErrorOutline,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    } else {
                        Text(
                            text = router!!.ssid,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = router!!.bssid,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (router!!.wpsSupported) {
                                StatusPill("WPS ${router!!.wpsVersion ?: ""}".trim(), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                router!!.wpsState?.let {
                                    StatusPill(it.replace(Regex("^\\d+\\s*\\((.*)\\)$"), "$1"), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                StatusPill("NO WPS ADVERTISED", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                            }
                            if (pbcAdvertised) {
                                StatusPill("PBC", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        KeyValueRow("BSSID", router!!.bssid, mono = true, copyable = true)
                        KeyValueRow(
                            "Radio",
                            buildString {
                                append("channel ${router!!.channel ?: "?"}")
                                router!!.frequencyMhz?.let { append(" · $it MHz") }
                                router!!.signalDbm?.let { append(" · $it dBm") }
                            },
                        )
                        KeyValueRow("Config methods", router!!.configMethods ?: "—")
                        KeyValueRow(
                            "Device",
                            listOfNotNull(
                                router!!.manufacturer,
                                router!!.modelName,
                                router!!.modelNumber,
                                router!!.deviceName,
                            ).joinToString(" · ").ifEmpty { "—" },
                        )
                        if (router!!.setupLocked) {
                            Spacer(Modifier.height(8.dp))
                            InfoBanner(
                                title = "AP setup locked flag",
                                body = "The scanned WPS information element reports AP Setup Locked = 1. The engine will still stop immediately on an explicit lockout response.",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Target SSID and BSSID identify one specific radio. Sibling routers are never auto-detected or auto-tested.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (resumable != null) {
                item {
                    InfoBanner(
                        title = "Audit already in progress",
                        body = "This router already has an unfinished audit (${resumable!!.state}). Only one attempt sequence can run per router at a time. Resume or requeue it from the audit screen instead of starting a duplicate test.",
                        icon = Icons.Rounded.LockOpen,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        action = {
                            Button(
                                onClick = { onOpenAudit(resumable!!.id) },
                                shape = RoundedCornerShape(12.dp),
                            ) { Text("Open audit") }
                        },
                    )
                }
            }
            if (routerCooldownUntil != null) {
                item {
                    InfoBanner(
                        title = "Router cooldown active · ${TimeFormat.formatCountdown(routerCooldownUntil - nowMs)} remaining",
                        body = "The persisted per-router cooldown blocks new probes until it expires. Resume is available only from the locked audit after expiry and explicit approval.",
                        icon = Icons.Rounded.Timer,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        action = resumable?.let {
                            {
                                OutlinedButton(
                                    onClick = { onOpenAudit(it.id) },
                                    shape = RoundedCornerShape(12.dp),
                                ) { Text("Open locked audit") }
                            }
                        },
                    )
                }
            }

            item {
                SectionCard(title = "Authorization attestation", icon = Icons.Rounded.CheckCircle) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setAttestationAccepted(!form.attestationAccepted) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Checkbox(
                            checked = form.attestationAccepted,
                            onCheckedChange = { viewModel.setAttestationAccepted(it) },
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f).padding(top = 10.dp)) {
                            Text(
                                text = "I own this network or have explicit permission to test it.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "This attestation is recorded in the audit report with a timestamp. Unauthorized testing is prohibited.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                SectionCard(title = "Candidate methods", icon = Icons.Rounded.Key) {
                    Text(
                        text = "Manual PIN",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = form.manualPin,
                        onValueChange = viewModel::setManualPin,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("WPS PIN (optional)") },
                        placeholder = { Text("8 digits, e.g. 12345670") },
                        singleLine = true,
                        isError = form.manualPinInvalid,
                        enabled = !form.includeBruteForce,
                        supportingText = {
                            Text(
                                if (form.manualPinInvalid) {
                                    "Invalid 8-digit PIN or checksum. Leave blank or correct it before starting."
                                } else {
                                    "Tested once before generated candidates. Valid WPS checksum is required."
                                },
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    ToggleRow(
                        title = "Curated default PINs",
                        body = "Finite list of ${PinUtils.curatedDefaultPins.size} common default PINs, starting with 12345670. No expansion or enumeration.",
                        checked = form.includeCurated,
                        onCheckedChange = viewModel::setIncludeCurated,
                        enabled = !form.includeBruteForce,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ToggleRow(
                        title = "BSSID-derived vendor PINs",
                        body = "Deterministic vendor algorithms computed from this one BSSID (24/28/32/36/40/44/48-bit, Asus, Airocon, D-Link, D-Link+1, EasyBox, TrendNet).",
                        checked = form.includeDerived,
                        onCheckedChange = viewModel::setIncludeDerived,
                        trailingNote = "${derivedPins.size} vendor PIN(s) derived for this BSSID",
                        enabled = !form.includeBruteForce,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Text(
                        text = "Imported PIN list",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "One 8-digit PIN per line. Invalid or duplicate entries are ignored with an explanation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = form.importedText,
                        onValueChange = viewModel::setImportedText,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("PIN list (optional)") },
                        placeholder = { Text("12345670\n00000000\n31957199") },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(14.dp),
                        supportingText = {
                            Text(
                                if (form.importedText.isBlank()) {
                                    "Paste one PIN per line. Validation uses the WPS checksum."
                                } else {
                                    "${importedResult.pins.size} valid PINs parsed. " +
                                        "${importedResult.invalidLines} invalid, ${importedResult.duplicateLines} duplicate."
                                },
                            )
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    ToggleRow(
                        title = "NULL PIN",
                        body = "Tests the empty-PIN WPS configuration once. Never repeated after a known failure.",
                        checked = form.includeNullPin,
                        onCheckedChange = viewModel::setIncludeNullPin,
                        enabled = !form.includeBruteForce,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ToggleRow(
                        title = "Pixie Dust (offline)",
                        body = "Uses one probe exchange to capture M1–M3 values, then runs pixiewps offline. If a PIN is recovered, it is tested once as a new candidate unless already a known failure.",
                        checked = form.includePixieDust,
                        onCheckedChange = viewModel::setIncludePixieDust,
                        enabled = !form.includeBruteForce,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ToggleRow(
                        title = "Push button (PBC)",
                        body = if (pbcAdvertised) {
                            "Sends WPS_PBC for this BSSID. You must physically press the router WPS button during the 60-second window."
                        } else {
                            "Router does not advertise PBC in its WPS config methods. Selecting this adds an unsupported entry and is not sent."
                        },
                        checked = form.includePbc,
                        onCheckedChange = viewModel::setIncludePbc,
                        enabled = pbcAdvertised && !form.includeBruteForce,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ToggleRow(
                        title = "Brute force (built-in 11,000-PIN sequence)",
                        body = "Tests every PIN in the predefined 11,000-entry WPS PIN sequence, one at a time. Stops immediately on WPS lockout. Respects per-router cooldown. Other methods are disabled while active.",
                        checked = form.includeBruteForce,
                        onCheckedChange = viewModel::setIncludeBruteForce,
                    )
                }
            }

            item {
                SectionCard(title = "Lockout cooldown", icon = Icons.Rounded.Timer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${router?.cooldownSeconds ?: 300} seconds",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Stored per router and editable. Probing stops automatically on explicit lockout or 3 consecutive no-response timeouts; resume is manual only after expiry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { showCooldownDialog = true },
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("Edit") }
                    }
                }
            }

            item {
                SectionCard(title = "Candidate schedule", icon = Icons.Rounded.Info) {
                    if (plan.isEmpty()) {
                        Text(
                            text = "Select at least one method or enter a valid PIN to preview the finite attempt schedule.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "${plan.size} candidate${if (plan.size == 1) "" else "s"} planned · $pendingCount pending · $skippedCount skipped/unsupported",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Known failures from previous audits are skipped with a visible reason. Previously successful PINs are tested first on later authorized audits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        plan.forEachIndexed { index, candidate ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${index + 1}.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(26.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = candidate.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "${candidate.method.name} · ${candidate.pin}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    val status = candidate.status.name
                                    val bg = when (candidate.status) {
                                        CandidateStatus.PENDING -> MaterialTheme.colorScheme.surfaceVariant
                                        else -> MaterialTheme.colorScheme.tertiaryContainer
                                    }
                                    StatusPill(
                                        text = when (candidate.status) {
                                            CandidateStatus.PENDING -> "PENDING"
                                            CandidateStatus.SKIPPED_KNOWN_FAILURE -> "SKIPPED · KNOWN"
                                            CandidateStatus.UNSUPPORTED -> "UNSUPPORTED"
                                            else -> status
                                        },
                                        containerColor = bg,
                                        contentColor = if (candidate.status == CandidateStatus.PENDING) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        },
                                    )
                                }
                                if (candidate.explanation != null) {
                                    Text(
                                        text = candidate.explanation.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 26.dp, top = 3.dp),
                                    )
                                }
                            }
                            if (index < plan.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    Button(
                        onClick = {
                            viewModel.startAudit(
                                onStarted = { auditId -> onOpenAudit(auditId) },
                                onStartBruteForce = { bssid -> onStartBruteForce(bssid) },
                            )
                        },
                        enabled = canStart,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (starting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Preparing authorized audit…")
                        } else {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Start authorized audit")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val reason = when {
                        router == null -> "Router details unavailable."
                        !router!!.wpsSupported -> "WPS is not advertised by this network; audit unavailable."
                        resumable != null -> "Unfinished audit exists for this router. Open it to resume or requeue."
                        routerCooldownUntil != null -> "Router cooldown active (${TimeFormat.formatCountdown(routerCooldownUntil - nowMs)} remaining)."
                        !form.attestationAccepted -> "Confirm the authorization attestation to continue."
                        form.manualPinInvalid -> "Fix or clear the invalid manual PIN."
                        plan.isEmpty() || pendingCount == 0 -> "No untried candidates remain in the selected methods."
                        else -> "By starting, framework Wi-Fi is briefly disabled while the root WPS engine tests only this BSSID."
                    }
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            item {
                InfoBanner(
                    title = "Root access required",
                    body = "Scanning and WPS tests use root shell commands and the bundled wpa_supplicant on wlan0. Grant Superuser access when Magisk prompts. Wi-Fi is restored when the audit ends, stops, locks out, or recovers after a crash.",
                    icon = Icons.Rounded.Info,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showCooldownDialog) {
        CooldownDialog(
            initialSeconds = router?.cooldownSeconds ?: 300,
            title = "Per-router cooldown seconds",
            onDismiss = { showCooldownDialog = false },
            onConfirm = { seconds ->
                viewModel.updateRouterCooldown(seconds)
                showCooldownDialog = false
            },
        )
    }
}
