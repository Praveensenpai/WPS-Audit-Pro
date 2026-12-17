package com.neko.wpsaudit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.CandidateMethod
import com.neko.wpsaudit.core.util.CandidateStatus
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.core.util.toCandidateStatus
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.AuditWithDetails
import com.neko.wpsaudit.data.db.CandidateEntity
import com.neko.wpsaudit.data.db.LockoutEventEntity
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.reports.ExportFormat
import com.neko.wpsaudit.ui.components.AppTopBar
import com.neko.wpsaudit.ui.components.AuditStatePill
import com.neko.wpsaudit.ui.components.CandidateStatusPill
import com.neko.wpsaudit.ui.components.CopyButton
import com.neko.wpsaudit.ui.components.InfoBanner
import com.neko.wpsaudit.ui.components.KeyValueRow
import com.neko.wpsaudit.ui.components.SectionCard
import com.neko.wpsaudit.ui.components.StatusPill

@Composable
fun AuditScreen(
    container: AppContainer,
    auditId: Long,
    onBack: () -> Unit,
) {
    val viewModel: AuditViewModel = viewModel(
        key = "audit-$auditId",
        factory = WpsViewModelFactory(container, auditId = auditId),
    )
    val details by viewModel.details.collectAsStateWithLifecycle()
    val router by viewModel.router.collectAsStateWithLifecycle()
    val liveLogs by viewModel.liveLogs.collectAsStateWithLifecycle()
    val passphrase by viewModel.passphrase.collectAsStateWithLifecycle()
    val nowMs by viewModel.nowMs.collectAsStateWithLifecycle()
    val actionInProgress by viewModel.actionInProgress.collectAsStateWithLifecycle()
    val exportInProgress by viewModel.exportInProgress.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var showExportDialog by remember { mutableStateOf(false) }

    val currentDetails = details
    val audit = currentDetails?.audit

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = audit?.ssid ?: "Audit",
                subtitle = audit?.let { "#${it.id} · ${it.bssid}" },
                onBack = onBack,
                actions = {
                    if (currentDetails != null) {
                        IconButton(onClick = { showExportDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Export report",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (currentDetails == null || audit == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Loading audit record…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 52.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (message != null) {
                    item {
                        InfoBanner(
                            title = "Audit action",
                            body = message.orEmpty(),
                            icon = Icons.Rounded.Info,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            action = {
                                TextButton(onClick = { viewModel.clearMessage() }) { Text("Dismiss") }
                            },
                        )
                    }
                }
                item {
                    AuditOverviewCard(
                        details = currentDetails,
                        router = router,
                        actionInProgress = actionInProgress,
                        onStop = { viewModel.stopAudit() },
                    )
                }
                item {
                    when (audit.state.toAuditState()) {
                        AuditState.SUCCESS -> SuccessCard(
                            audit = audit,
                            passphrase = passphrase,
                        )
                        AuditState.LOCKED, AuditState.COOLDOWN_EXPIRED -> LockoutCard(
                            audit = audit,
                            router = router,
                            nowMs = nowMs,
                            actionInProgress = actionInProgress,
                            onResume = { viewModel.resumeAudit() },
                            pendingCount = currentDetails.candidates.count {
                                it.status.toCandidateStatus() == CandidateStatus.PENDING
                            },
                        )
                        AuditState.INTERRUPTED -> InterruptedCard(
                            audit = audit,
                            actionInProgress = actionInProgress,
                            pendingCount = currentDetails.candidates.count {
                                it.status.toCandidateStatus() == CandidateStatus.PENDING
                            },
                            onResume = { viewModel.resumeAudit() },
                        )
                        AuditState.RUNNING -> RunningCard(
                            details = currentDetails,
                            liveLogs = liveLogs,
                            actionInProgress = actionInProgress,
                            onStop = { viewModel.stopAudit() },
                        )
                        AuditState.FAILED, AuditState.UNSUPPORTED, AuditState.STOPPED -> TerminalExplanationCard(audit)
                    }
                }
                if (currentDetails.lockoutEvents.isNotEmpty()) {
                    item {
                        LockoutHistoryCard(events = currentDetails.lockoutEvents)
                    }
                }
                item {
                    CandidateHistoryCard(
                        audit = audit,
                        router = router,
                        candidates = currentDetails.candidates,
                        nowMs = nowMs,
                        actionInProgress = actionInProgress,
                        onRequeueAndResume = { candidateId -> viewModel.requeueAndResume(candidateId) },
                    )
                }
                item {
                    InfoBanner(
                        title = "Report & privacy",
                        body = "Exports include the attestation, router identity, every attempt/skip explanation, lockout events, and timestamps. Recovered passphrases are excluded unless you explicitly opt in while they remain in memory.",
                        icon = Icons.Rounded.Info,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showExportDialog && currentDetails != null) {
        ExportDialog(
            auditId = auditId,
            passphraseAvailable = passphrase != null,
            exporting = exportInProgress,
            onDismiss = { showExportDialog = false },
            onExport = { format, includePass ->
                viewModel.exportReport(format, includePass)
                showExportDialog = false
            },
        )
    }
}

@Composable
private fun AuditOverviewCard(
    details: AuditWithDetails,
    router: RouterEntity?,
    actionInProgress: Boolean,
    onStop: () -> Unit,
) {
    val audit = details.audit
    val scheme = MaterialTheme.colorScheme
    val fraction = if (audit.totalCandidates > 0) {
        (audit.finishedCandidates.toFloat() / audit.totalCandidates.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val state = audit.state.toAuditState()
    SectionCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = audit.ssid,
                    style = MaterialTheme.typography.headlineSmall,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = audit.bssid,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.primary,
                )
            }
            Spacer(Modifier.width(8.dp))
            AuditStatePill(audit.state)
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(99.dp)),
            color = when (state) {
                AuditState.SUCCESS -> scheme.primary
                AuditState.LOCKED, AuditState.FAILED -> scheme.error
                AuditState.COOLDOWN_EXPIRED, AuditState.INTERRUPTED -> scheme.tertiary
                else -> scheme.primary
            },
            trackColor = scheme.surfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${audit.finishedCandidates} of ${audit.totalCandidates} candidates finished · ${audit.physicalAttempts} physical attempt${if (audit.physicalAttempts == 1) "" else "s"}",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        KeyValueRow("Router", "${router?.manufacturer ?: "—"} · ${router?.modelName ?: "unknown model"}")
        KeyValueRow("WPS", "${router?.wpsVersion ?: "—"} · ${router?.wpsState ?: "—"}")
        KeyValueRow("Methods", audit.methodsCsv.ifBlank { "—" })
        KeyValueRow("Created", TimeFormat.formatDateTime(audit.createdAtMs))
        if (audit.finishedAtMs != null) {
            KeyValueRow("Finished", TimeFormat.formatDateTime(audit.finishedAtMs))
        }
        KeyValueRow("Attestation", audit.attestationStatement)
        KeyValueRow("Attested at", TimeFormat.formatDateTime(audit.attestationAtMs))
        if (audit.stateExplanation != null && state != AuditState.RUNNING) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = audit.stateExplanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        if (state == AuditState.RUNNING || state == AuditState.LOCKED || state == AuditState.COOLDOWN_EXPIRED) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onStop,
                enabled = !actionInProgress,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (actionInProgress) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text("Stop audit")
            }
        }
    }
}

@Composable
private fun SuccessCard(audit: AuditEntity, passphrase: String?) {
    val scheme = MaterialTheme.colorScheme
    val isPbc = audit.successMethod == CandidateMethod.PBC.name
    val pinLabel = if (isPbc) "Push-button pairing — no PIN" else (audit.successPin ?: "—")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.linearGradient(
                    listOf(
                        scheme.primaryContainer.copy(alpha = 0.65f),
                        scheme.surfaceContainer,
                    ),
                ),
            ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Authorized test succeeded",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Matched WPS PIN",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = pinLabel,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = if (isPbc) FontFamily.Default else FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (!isPbc) CopyButton(text = audit.successPin ?: "")
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Recovered Wi-Fi password",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(5.dp))
            if (passphrase != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.inverseSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = passphrase,
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = FontFamily.Monospace,
                            color = scheme.inverseOnSurface,
                            modifier = Modifier.weight(1f),
                        )
                        CopyButton(text = passphrase)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Shown for this session only; not persisted to the database and excluded from exports unless you opt in.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Passphrase was not persisted. Re-run the authorized test to display it again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onTertiaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            KeyValueRow("Configuration", audit.successLabel ?: audit.successMethod ?: "—")
            KeyValueRow("Completed", TimeFormat.formatDateTime(audit.successAtMs ?: audit.finishedAtMs))
            if (audit.successMethod == CandidateMethod.PIXIE_DUST.name) {
                KeyValueRow("Method", "Pixie Dust probe / offline recovery")
            }
        }
    }
}

@Composable
private fun LockoutCard(
    audit: AuditEntity,
    router: RouterEntity?,
    nowMs: Long,
    actionInProgress: Boolean,
    onResume: () -> Unit,
    pendingCount: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val state = audit.state.toAuditState()
    val until = audit.cooldownUntilMs ?: router?.lockoutUntilMs
    val remaining = (until ?: 0L) - nowMs
    val explicit = audit.lockoutKind != "SUSPECTED_LOCKED"
    SectionCard(
        title = "WPS lockout detected",
        icon = Icons.Rounded.Lock,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = scheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = if (explicit) "EXPLICIT LOCKOUT" else "SUSPECTED_LOCKED",
                        containerColor = scheme.error,
                        contentColor = scheme.onError,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (explicit) "config_error=15" else "3 consecutive timeouts",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onErrorContainer,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (explicit) {
                        "The router reported a WPS lockout (config error 15). Probing stopped immediately. Resume unlocks only after the persisted cooldown expires and you approve it."
                    } else {
                        "Three consecutive attempts received no WPS response. Probing stopped as SUSPECTED_LOCKED (not a confirmed lockout). Resume unlocks only after the persisted cooldown expires and you approve it."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onErrorContainer,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (state == AuditState.LOCKED && remaining > 0) {
            Text(
                text = "COOLDOWN REMAINING",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = TimeFormat.formatCountdown(remaining),
                style = MaterialTheme.typography.displaySmall,
                fontFamily = FontFamily.Monospace,
                color = scheme.error,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Cooldown active until ${TimeFormat.formatDateTime(until)}. No probing occurs in the background; Resume stays locked until this reaches zero.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        } else {
            InfoBanner(
                title = "Cooldown has expired",
                body = "No background probing has occurred. Approve Resume to continue with pending candidates.",
                icon = Icons.Rounded.LockOpen,
                containerColor = scheme.tertiaryContainer,
                contentColor = scheme.onTertiaryContainer,
            )
            Spacer(Modifier.height(12.dp))
            if (pendingCount > 0) {
                Button(
                    onClick = onResume,
                    enabled = !actionInProgress,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (actionInProgress) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = scheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Resume after cooldown")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Explicit approval is required. Unverified candidates from the lockout stay excluded unless you requeue one below; the lockout record remains in history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "No pending candidates remain. Requeue an unverified candidate explicitly below, or start a new authorized audit. Known failures remain excluded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Cooldown length is stored per router (currently ${router?.cooldownSeconds ?: 300} seconds) and survives restarts. Use the setup screen to edit it before future tests.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InterruptedCard(
    audit: AuditEntity,
    actionInProgress: Boolean,
    pendingCount: Int,
    onResume: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SectionCard(title = "Audit interrupted", icon = Icons.Rounded.Warning) {
        Text(
            text = audit.stateExplanation
                ?: "The app was closed while a test was in flight. The in-flight PIN is marked INTERRUPTED_UNKNOWN and will not be retried silently. You can explicitly requeue it and resume.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (pendingCount > 0) {
            Button(
                onClick = onResume,
                enabled = !actionInProgress,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Resume pending candidates")
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "The interrupted candidate below stays excluded unless you explicitly requeue it. Pending candidates continue from where the audit left off.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "No pending candidates remain. Explicitly requeue the interrupted candidate below to try it again, or start a new authorized audit.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RunningCard(
    details: AuditWithDetails,
    liveLogs: List<String>,
    actionInProgress: Boolean,
    onStop: () -> Unit,
) {
    val audit = details.audit
    val scheme = MaterialTheme.colorScheme
    val isPbc = audit.currentMethod == CandidateMethod.PBC.name
    SectionCard(title = "Current attempt", icon = Icons.Rounded.PlayArrow) {
        if (audit.currentPin != null) {
            Text(
                text = audit.currentLabel ?: audit.currentMethod ?: "Candidate",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isPbc) "Push-button pairing (no PIN)" else audit.currentPin ?: "",
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = if (isPbc) FontFamily.Default else FontFamily.Monospace,
                color = scheme.primary,
            )
            if (isPbc) {
                Spacer(Modifier.height(10.dp))
                InfoBanner(
                    title = "Press the router WPS button now",
                    body = "Push-button pairing in progress for this BSSID. Waiting up to 60 seconds for WPS-PBC credential events. Keep the phone near the router.",
                    icon = Icons.Rounded.Info,
                    containerColor = scheme.secondaryContainer,
                    contentColor = scheme.onSecondaryContainer,
                )
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "In flight — waiting for router response or timeout. A timeout counts toward the 3-consecutive no-response lockout safeguard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Preparing next candidate / waiting for engine…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Live engine feed",
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (liveLogs.isEmpty()) {
                Text(
                    text = "Engine output appears here while a test is running.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            } else {
                Text(
                    text = liveLogs.takeLast(18).joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                    maxLines = 30,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onStop,
            enabled = !actionInProgress,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
            shape = RoundedCornerShape(14.dp),
        ) {
            if (actionInProgress) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text("Stop audit")
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Stopping marks the in-flight attempt UNVERIFIED_INTERRUPTED, cancels pending candidates, and restores Wi-Fi. Nothing retries silently.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TerminalExplanationCard(audit: AuditEntity) {
    val state = audit.state.toAuditState()
    val title = when (state) {
        AuditState.FAILED -> "No working PIN found"
        AuditState.UNSUPPORTED -> "WPS test unsupported"
        AuditState.STOPPED -> "Audit stopped"
        else -> "Audit finished"
    }
    val icon = when (state) {
        AuditState.FAILED, AuditState.UNSUPPORTED -> Icons.Rounded.ErrorOutline
        AuditState.STOPPED -> Icons.Rounded.Stop
        else -> Icons.Rounded.Info
    }
    val scheme = MaterialTheme.colorScheme
    SectionCard(title = title, icon = icon) {
        Text(
            text = audit.stateExplanation ?: "No additional explanation was recorded.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        if (audit.stopReason != null) {
            Spacer(Modifier.height(8.dp))
            KeyValueRow("Stop reason", audit.stopReason)
        }
    }
}

@Composable
private fun LockoutHistoryCard(events: List<LockoutEventEntity>) {
    val scheme = MaterialTheme.colorScheme
    SectionCard(title = "Lockout events", icon = Icons.Rounded.Lock) {
        events.sortedByDescending { it.detectedAtMs }.forEachIndexed { index, event ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = if (event.kind == "SUSPECTED_LOCKED") "SUSPECTED_LOCKED" else "EXPLICIT LOCKOUT",
                        containerColor = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = TimeFormat.formatDateTime(event.detectedAtMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Cooldown", "${event.cooldownSeconds} seconds")
                KeyValueRow("Cooldown until", TimeFormat.formatDateTime(event.cooldownUntilMs))
                KeyValueRow("Source PIN", "${event.sourcePin ?: "—"} (${event.sourceMethod ?: "—"})", mono = true)
                Text(
                    text = event.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (index < events.lastIndex) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun CandidateHistoryCard(
    audit: AuditEntity,
    router: RouterEntity?,
    candidates: List<CandidateEntity>,
    nowMs: Long,
    actionInProgress: Boolean,
    onRequeueAndResume: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val auditState = audit.state.toAuditState()
    val cooldownActive = (router?.lockoutUntilMs ?: audit.cooldownUntilMs ?: 0L) > nowMs
    SectionCard(title = "Recorded attempt history", icon = Icons.Rounded.History) {
        Text(
            text = "Skipped candidates are listed with their reason and are never sent to the router. Known failed PINs are never repeated automatically.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        candidates.sortedBy { it.orderIndex }.forEachIndexed { index, candidate ->
            val status = candidate.status.toCandidateStatus()
            val isPbc = candidate.method == CandidateMethod.PBC.name
            val canRequeueFromState = when (status) {
                CandidateStatus.INTERRUPTED_UNKNOWN -> auditState == AuditState.INTERRUPTED
                CandidateStatus.UNVERIFIED_INTERRUPTED ->
                    auditState == AuditState.COOLDOWN_EXPIRED ||
                        auditState == AuditState.STOPPED ||
                        auditState == AuditState.FAILED ||
                        auditState == AuditState.INTERRUPTED
                else -> false
            }
            val canRequeue = canRequeueFromState && !cooldownActive && !actionInProgress &&
                auditState != AuditState.RUNNING && auditState != AuditState.SUCCESS
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = when (status) {
                    CandidateStatus.IN_FLIGHT -> scheme.secondaryContainer.copy(alpha = 0.35f)
                    CandidateStatus.SUCCESS -> scheme.primaryContainer.copy(alpha = 0.35f)
                    CandidateStatus.FAILED, CandidateStatus.FAILED_LOCKOUT -> scheme.errorContainer.copy(alpha = 0.22f)
                    CandidateStatus.SKIPPED_KNOWN_FAILURE -> scheme.tertiaryContainer.copy(alpha = 0.2f)
                    else -> scheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    1.dp,
                    when (status) {
                        CandidateStatus.IN_FLIGHT -> scheme.secondary.copy(alpha = 0.6f)
                        CandidateStatus.SUCCESS -> scheme.primary.copy(alpha = 0.55f)
                        CandidateStatus.FAILED, CandidateStatus.FAILED_LOCKOUT -> scheme.error.copy(alpha = 0.35f)
                        else -> scheme.outlineVariant.copy(alpha = 0.4f)
                    },
                ),
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "${candidate.orderIndex + 1}.",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp).width(26.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = scheme.onSurface,
                            )
                            Text(
                                text = if (isPbc) "PBC (push-button, no PIN)" else candidate.pin,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = if (isPbc) FontFamily.Default else FontFamily.Monospace,
                                color = scheme.primary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        CandidateStatusPill(candidate.status)
                    }
                    if (candidate.previouslySucceeded) {
                        Spacer(Modifier.height(6.dp))
                        StatusPill(
                            "PREVIOUSLY SUCCESSFUL · PRIORITIZED",
                            scheme.primaryContainer,
                            scheme.onPrimaryContainer,
                        )
                    }
                    val meta = buildList {
                        add(candidate.method)
                        if (candidate.startedAtMs != null) add("started ${TimeFormat.formatClock(candidate.startedAtMs)}")
                        if (candidate.finishedAtMs != null) add("finished ${TimeFormat.formatClock(candidate.finishedAtMs)}")
                        if (candidate.wpsMessage != null || candidate.configError != null) {
                            add("msg=${candidate.wpsMessage ?: "?"} config_error=${candidate.configError ?: "?"}")
                        }
                    }.joinToString(" · ")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                    if (!candidate.explanation.isNullOrBlank()) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = candidate.explanation.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    if (status == CandidateStatus.UNVERIFIED_INTERRUPTED &&
                        auditState == AuditState.LOCKED &&
                        cooldownActive
                    ) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Excluded from automatic retry. Manual requeue becomes available after the cooldown expires and explicit approval.",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.tertiary,
                        )
                    }
                    if (canRequeue) {
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(
                            onClick = { onRequeueAndResume(candidate.id) },
                            enabled = !actionInProgress,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(
                                if (status == CandidateStatus.INTERRUPTED_UNKNOWN) {
                                    "Requeue interrupted PIN & resume"
                                } else {
                                    "Requeue unverified PIN & resume"
                                },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Explicit approval required: previous outcome ${candidate.status} is not retried automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.tertiary,
                        )
                    }
                }
            }
            if (index < candidates.lastIndex) {
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun ExportDialog(
    auditId: Long,
    passphraseAvailable: Boolean,
    exporting: Boolean,
    onDismiss: () -> Unit,
    onExport: (ExportFormat, Boolean) -> Unit,
) {
    var format by remember { mutableStateOf(ExportFormat.HTML) }
    var includePassphrase by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export audit report") },
        text = {
            Column {
                Text(
                    text = "Includes authorization attestation, router identity, every attempt/skip reason, lockout events, and timestamps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Format",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = format == ExportFormat.HTML,
                        onClick = { format = ExportFormat.HTML },
                        label = { Text("HTML report") },
                    )
                    FilterChip(
                        selected = format == ExportFormat.JSON,
                        onClick = { format = ExportFormat.JSON },
                        label = { Text("JSON data") },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Checkbox(
                        checked = includePassphrase && passphraseAvailable,
                        onCheckedChange = { includePassphrase = it },
                        enabled = passphraseAvailable,
                    )
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f).padding(top = 10.dp)) {
                        Text(
                            text = "Include recovered Wi-Fi passphrase",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (passphraseAvailable) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = if (passphraseAvailable) {
                                "Off by default. The passphrase is written into this report only if you explicitly opt in. It remains unavailable after app restart."
                            } else {
                                "Passphrase unavailable in memory after restart. Export without it or re-run the authorized test."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Report #$auditId · generated locally under the app's reports folder and shared via the system share sheet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onExport(format, includePassphrase && passphraseAvailable) },
                enabled = !exporting,
            ) { Text(if (exporting) "Exporting…" else "Export & share") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
