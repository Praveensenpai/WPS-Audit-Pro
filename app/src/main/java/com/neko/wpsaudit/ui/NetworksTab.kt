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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.data.db.AuditEntity
import com.neko.wpsaudit.data.db.RouterEntity
import com.neko.wpsaudit.ui.components.EmptyStateCard
import com.neko.wpsaudit.ui.components.GradientHero
import com.neko.wpsaudit.ui.components.InfoBanner
import com.neko.wpsaudit.ui.components.StatusPill
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

@Composable
fun NetworksTab(
    viewModel: HomeViewModel,
    resumableByBssid: Map<String, AuditEntity>,
    nowMs: Long,
    onOpenRouter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val routers by viewModel.routers.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val scanError by viewModel.scanError.collectAsStateWithLifecycle()
    val scanInfo by viewModel.scanInfo.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var wpsOnly by rememberSaveable { mutableStateOf(true) }

    val filtered = routers.filter { router ->
        val matchesWps = !wpsOnly || router.wpsSupported
        val q = query.trim().lowercase(Locale.US)
        val matchesQuery = q.isEmpty() ||
            router.ssid.lowercase(Locale.US).contains(q) ||
            router.bssid.lowercase(Locale.US).contains(q)
        matchesWps && matchesQuery
    }
    val lastScan = routers.maxOfOrNull { it.lastScannedAtMs }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GradientHero(
                eyebrow = "Authorized Wi-Fi auditing",
                title = "Find a WPS target",
                body = "Scan with root iw, pick one specific BSSID, attest ownership or permission, then run a bounded PIN schedule with lockout-aware tracking.",
            )
        }
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (lastScan != null) "Last scan ${TimeFormat.formatRelative(lastScan, nowMs)}" else "Not scanned yet",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Root nl80211 scan · ${routers.size} network${if (routers.size == 1) "" else "s"} stored · WPS state read from beacons",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Button(
                            onClick = { viewModel.scanNetworks() },
                            enabled = !scanning,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            if (scanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(7.dp))
                            Text(if (scanning) "Scanning…" else "Scan")
                        }
                    }
                }
            }
        }
        if (scanError != null) {
            item {
                InfoBanner(
                    title = "Scan failed",
                    body = scanError.orEmpty(),
                    icon = Icons.Rounded.ErrorOutline,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        } else if (scanInfo != null) {
            item {
                InfoBanner(
                    title = "Scan complete",
                    body = scanInfo.orEmpty(),
                    icon = Icons.Rounded.Wifi,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search SSID or BSSID") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Text("×", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = wpsOnly,
                    onClick = { wpsOnly = !wpsOnly },
                    label = { Text("WPS capable only") },
                )
                Text(
                    text = "${filtered.size} shown",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (filtered.isEmpty()) {
            item {
                if (routers.isEmpty()) {
                    EmptyStateCard(
                        title = if (scanning) "Scanning nearby networks…" else "No networks scanned yet",
                        body = if (scanning) {
                            "The root iw scan is running. Results will appear here as soon as the scan finishes."
                        } else {
                            "Start a root scan to discover nearby access points and their WPS capabilities. Grant Superuser access if Magisk prompts."
                        },
                        icon = Icons.Rounded.Wifi,
                        action = {
                            Button(onClick = { viewModel.scanNetworks() }, enabled = !scanning) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Scan networks")
                            }
                        },
                    )
                } else {
                    EmptyStateCard(
                        title = if (wpsOnly && routers.none { it.wpsSupported }) "No WPS networks found" else "No matching networks",
                        body = if (wpsOnly) {
                            "Turn off “WPS capable only” to inspect all scanned access points. Non-WPS networks cannot be audited."
                        } else {
                            "Try a different SSID or BSSID search."
                        },
                        icon = Icons.Rounded.WifiOff,
                    )
                }
            }
        } else {
            items(filtered, key = { it.bssid }) { router ->
                RouterCard(
                    router = router,
                    resumable = resumableByBssid[router.bssid],
                    nowMs = nowMs,
                    onClick = { onOpenRouter(router.bssid) },
                )
            }
        }
        item {
            Text(
                text = "Only audit networks you own or have explicit permission to test. Sibling BSSIDs are never auto-detected or auto-tested.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun RouterCard(
    router: RouterEntity,
    resumable: AuditEntity?,
    nowMs: Long,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = router.wpsSupported, onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (router.wpsSupported) scheme.surfaceContainer else scheme.surfaceContainerLow,
        ),
        border = CardDefaults.outlinedCardBorder(enabled = true),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (router.wpsSupported) scheme.primaryContainer else scheme.surfaceVariant,
                ) {
                    Icon(
                        imageVector = if (router.wpsSupported) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = if (router.wpsSupported) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp).size(21.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = router.ssid,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (router.wpsSupported) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = router.bssid,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                val signed = router.signalDbm
                if (signed != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "$signed dBm",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                signed >= -60 -> scheme.primary
                                signed >= -75 -> scheme.tertiary
                                else -> scheme.error
                            },
                        )
                        Text(
                            text = buildString {
                                append("ch ${router.channel ?: "?"}")
                                router.frequencyMhz?.let { freq ->
                                    append(" · ")
                                    append(if (freq >= 5900) "6 GHz" else if (freq >= 5000) "5 GHz" else "2.4 GHz")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (router.wpsSupported) {
                    StatusPill("WPS", scheme.primaryContainer, scheme.onPrimaryContainer)
                    val stateText = router.wpsState?.let { stripNumericPrefix(it) }
                    if (!stateText.isNullOrBlank()) {
                        StatusPill(stateText, scheme.surfaceVariant, scheme.onSurfaceVariant)
                    }
                    if ((router.configMethods ?: "").contains("PBC", ignoreCase = true)) {
                        StatusPill("PBC", scheme.secondaryContainer, scheme.onSecondaryContainer)
                    }
                } else {
                    StatusPill("NO WPS", scheme.surfaceVariant, scheme.onSurfaceVariant)
                }
                if (router.setupLocked) {
                    StatusPill("AP LOCKED", scheme.errorContainer, scheme.onErrorContainer)
                }
                val lockUntil = router.lockoutUntilMs
                if (lockUntil != null && lockUntil > nowMs) {
                    StatusPill(
                        "COOLDOWN ${TimeFormat.formatCountdown(lockUntil - nowMs)}",
                        scheme.errorContainer,
                        scheme.onErrorContainer,
                    )
                } else if (resumable != null) {
                    val state = resumable.state.toAuditState()
                    val label = when (state) {
                        AuditState.RUNNING -> "AUDIT RUNNING"
                        AuditState.LOCKED -> "LOCKED"
                        AuditState.COOLDOWN_EXPIRED -> "RESUME READY"
                        AuditState.INTERRUPTED -> "INTERRUPTED"
                        else -> "AUDIT ACTIVE"
                    }
                    StatusPill(label, scheme.tertiaryContainer, scheme.onTertiaryContainer)
                }
            }
            val detailLine = listOfNotNull(
                router.wpsVersion?.let { "WPS $it" },
                router.configMethods,
                listOfNotNull(router.manufacturer, router.modelName).joinToString(" ").takeIf { it.isNotBlank() },
                router.deviceName,
            ).joinToString(" · ")
            if (detailLine.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = detailLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    !router.wpsSupported -> "No WPS advertised — audit unavailable"
                    resumable != null -> "Open to view the existing audit or manage cooldown"
                    else -> "Tap to configure an authorized audit"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (router.wpsSupported) scheme.primary else scheme.outline,
            )
        }
    }
}

private fun stripNumericPrefix(value: String): String {
    val trimmed = value.trim()
    return Regex("^\\d+\\s*\\((.*)\\)$").find(trimmed)?.groupValues?.get(1) ?: trimmed
}
