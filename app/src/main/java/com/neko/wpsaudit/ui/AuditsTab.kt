package com.neko.wpsaudit.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.ui.components.AuditStatePill
import com.neko.wpsaudit.ui.components.EmptyStateCard
import com.neko.wpsaudit.ui.components.GradientHero
import com.neko.wpsaudit.ui.components.StatusPill

private enum class AuditFilter(val label: String) {
    ALL("All"),
    SUCCESS("Success"),
    LOCKED("Locked"),
    ACTIVE("Active"),
}

@Composable
fun AuditsTab(
    viewModel: HomeViewModel,
    nowMs: Long,
    onOpenAudit: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val audits by viewModel.audits.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(AuditFilter.ALL) }

    val filtered = audits.filter { audit ->
        val state = audit.state.toAuditState()
        when (filter) {
            AuditFilter.ALL -> true
            AuditFilter.SUCCESS -> state == AuditState.SUCCESS
            AuditFilter.LOCKED -> state == AuditState.LOCKED || state == AuditState.COOLDOWN_EXPIRED
            AuditFilter.ACTIVE -> state == AuditState.RUNNING || state == AuditState.INTERRUPTED
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GradientHero(
                eyebrow = "Persistent audit ledger",
                title = "Attempt history & reports",
                body = "Every audit keeps its attestation, candidate schedule, skip reasons, lockout events, and terminal state across restarts.",
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuditFilter.entries.forEach { entry ->
                    FilterChip(
                        selected = filter == entry,
                        onClick = { filter = entry },
                        label = { Text(entry.label) },
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (audits.isEmpty()) "No audits yet" else "No audits in this filter",
                    body = if (audits.isEmpty()) {
                        "Select a WPS-capable network from the Networks tab and complete the authorization attestation to start."
                    } else {
                        "Choose All to see every recorded audit."
                    },
                    icon = Icons.Rounded.History,
                )
            }
        } else {
            items(filtered, key = { it.id }) { audit ->
                AuditCard(audit = audit, nowMs = nowMs, onClick = { onOpenAudit(audit.id) })
            }
        }
    }
}

@Composable
private fun AuditCard(audit: AuditEntity, nowMs: Long, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val state = audit.state.toAuditState()
    val active = state == AuditState.RUNNING || state == AuditState.LOCKED ||
        state == AuditState.COOLDOWN_EXPIRED || state == AuditState.INTERRUPTED
    val border = when (state) {
        AuditState.RUNNING -> BorderStroke(1.5.dp, scheme.primary.copy(alpha = 0.7f))
        AuditState.LOCKED -> BorderStroke(1.5.dp, scheme.error.copy(alpha = 0.7f))
        AuditState.COOLDOWN_EXPIRED, AuditState.INTERRUPTED -> BorderStroke(1.5.dp, scheme.tertiary.copy(alpha = 0.7f))
        else -> CardDefaults.outlinedCardBorder(enabled = true)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        border = border,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = when (state) {
                        AuditState.SUCCESS -> scheme.primaryContainer
                        AuditState.LOCKED -> scheme.errorContainer
                        AuditState.RUNNING -> scheme.secondaryContainer
                        else -> scheme.surfaceVariant
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = when (state) {
                            AuditState.SUCCESS -> scheme.onPrimaryContainer
                            AuditState.LOCKED -> scheme.onErrorContainer
                            AuditState.RUNNING -> scheme.onSecondaryContainer
                            else -> scheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = audit.ssid,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = audit.bssid,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                AuditStatePill(audit.state)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (audit.state == "SUCCESS" && audit.successPin != null) {
                    StatusPill(
                        "PIN ${audit.successPin}",
                        scheme.primaryContainer,
                        scheme.onPrimaryContainer,
                    )
                }
                if (state == AuditState.LOCKED && audit.cooldownUntilMs != null && audit.cooldownUntilMs > nowMs) {
                    StatusPill(
                        "COOLDOWN ${TimeFormat.formatCountdown(audit.cooldownUntilMs - nowMs)}",
                        scheme.errorContainer,
                        scheme.onErrorContainer,
                    )
                }
                if (audit.lockoutKind != null && (state == AuditState.LOCKED || state == AuditState.COOLDOWN_EXPIRED)) {
                    StatusPill(
                        if (audit.lockoutKind == "SUSPECTED_LOCKED") "SUSPECTED LOCK" else "EXPLICIT LOCK",
                        scheme.tertiaryContainer,
                        scheme.onTertiaryContainer,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${audit.physicalAttempts} physical attempt${if (audit.physicalAttempts == 1) "" else "s"} · " +
                    "${audit.finishedCandidates}/${audit.totalCandidates} candidates finished",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Created ${TimeFormat.formatShort(audit.createdAtMs)}" +
                    (audit.finishedAtMs?.let { " · finished ${TimeFormat.formatShort(it)}" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            if (audit.stateExplanation != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = audit.stateExplanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (active) "Tap to open live/recovery controls" else "Tap to open detailed report",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
            )
        }
    }
}
