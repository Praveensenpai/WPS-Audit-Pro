package com.neko.wpsaudit.ui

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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neko.wpsaudit.core.util.ThemeMode
import com.neko.wpsaudit.data.settings.UserSettings
import com.neko.wpsaudit.ui.components.GradientHero
import com.neko.wpsaudit.ui.components.InfoBanner
import com.neko.wpsaudit.ui.components.SectionCard
import com.neko.wpsaudit.ui.components.StatusPill
import com.neko.wpsaudit.ui.components.ToggleRow

@Composable
fun SettingsTab(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val resetting by viewModel.resetting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var showCooldownDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            GradientHero(
                eyebrow = "Application controls",
                title = "Settings & boundaries",
                body = "Tune cooldown and appearance. Safety limits remain fixed: finite candidate lists, no lockout evasion, and passphrases stay in memory.",
            )
        }
        if (message != null) {
            item {
                InfoBanner(
                    title = "Settings updated",
                    body = message.orEmpty(),
                    icon = Icons.Rounded.CheckCircle,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    action = {
                        TextButton(onClick = { viewModel.clearMessage() }) { Text("Dismiss") }
                    },
                )
            }
        }
        item {
            SectionCard(title = "Default router cooldown", icon = Icons.Rounded.Timer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${settings.defaultCooldownSeconds} seconds",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Applied when a router is first scanned. Existing routers keep their own editable cooldown. Default is 300 seconds (30–7200 allowed).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(
                        onClick = { showCooldownDialog = true },
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Edit") }
                }
            }
        }
        item {
            SectionCard(title = "Appearance", icon = Icons.Rounded.Settings) {
                Text(
                    text = "Theme mode",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        val label = when (mode) {
                            ThemeMode.SYSTEM -> "System"
                            ThemeMode.DARK -> "Dark"
                            ThemeMode.LIGHT -> "Light"
                        }
                        if (selected) {
                            Button(
                                onClick = { viewModel.setThemeMode(mode) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text(label) }
                        } else {
                            FilledTonalButton(
                                onClick = { viewModel.setThemeMode(mode) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text(label) }
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "Safety boundaries", icon = Icons.Rounded.Security) {
                BoundaryRow("Authorized networks only", "Every audit requires a fresh ownership or permission attestation recorded with a timestamp.")
                BoundaryRow("Finite candidate methods", "Manual PIN, curated defaults, BSSID vendor derivations, imported list (max 20), NULL PIN, Pixie Dust, and PBC only. No keyspace enumeration or unrestricted brute force.")
                BoundaryRow("No credential extraction", "Only WPS protocol exchanges are observed. No credential theft or extraction from unrelated apps or storage.")
                BoundaryRow("No lockout evasion", "Explicit WPS lockout stops immediately. Three consecutive no-response timeouts stop as SUSPECTED_LOCKED. Cooldowns persist per router and resume is manual.")
                BoundaryRow("No automatic repeats", "Known failed PINs are skipped with a visible explanation. Interrupted candidates require explicit requeue.")
            }
        }
        item {
            SectionCard(title = "Root engine", icon = Icons.Rounded.Lock) {
                Text(
                    text = "Root access is required for nl80211 scans and the bundled wpa_supplicant engine. Framework Wi-Fi is disabled during a test and restored when the audit finishes, stops, locks out, or is recovered after a crash. Only one audit uses the WPS engine at a time. Sibling BSSIDs are never auto-tested.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "Passphrase privacy", icon = Icons.Rounded.Info) {
                Text(
                    text = "Recovered passphrases are held in engine memory only. They are never written to the Room database, audit history, or default reports. Export requires an explicit opt-in checkbox while the passphrase is still available in the current app session; it becomes unavailable after process death.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("IN-MEMORY ONLY", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    StatusPill("EXPORT OPT-IN", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
        item {
            SectionCard(title = "Danger zone", icon = Icons.Rounded.Delete) {
                Text(
                    text = "Delete all routers, audits, attempts, lockout history, and cached reports. This also stops any running audit and restores Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showResetDialog = true },
                    enabled = !resetting,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (resetting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Delete all audit data")
                }
            }
        }
        item {
            Text(
                text = "WPS Audit v1.0.0 · Bundled wpa_supplicant, wpa_cli, iw, and pixiewps components with licenses included in the app assets.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    if (showCooldownDialog) {
        CooldownDialog(
            initialSeconds = settings.defaultCooldownSeconds,
            title = "Default cooldown seconds",
            onDismiss = { showCooldownDialog = false },
            onConfirm = { seconds ->
                viewModel.setDefaultCooldown(seconds)
                showCooldownDialog = false
            },
        )
    }
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Delete all audit data?") },
            text = {
                Text("This permanently removes router profiles, every audit record, attempt history, cooldown state, and cached reports. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        viewModel.resetAllData()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete everything") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun BoundaryRow(title: String, body: String) {
    Row(modifier = Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 2.dp).size(17.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun CooldownDialog(
    initialSeconds: Int,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var text by remember(initialSeconds) { mutableStateOf(initialSeconds.toString()) }
    val parsed = text.trim().toIntOrNull()
    val valid = parsed != null && parsed in UserSettings.MIN_COOLDOWN_SECONDS..UserSettings.MAX_COOLDOWN_SECONDS
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    text = "Enter a whole number of seconds between ${UserSettings.MIN_COOLDOWN_SECONDS} and ${UserSettings.MAX_COOLDOWN_SECONDS}. The default is ${UserSettings.DEFAULT_COOLDOWN_SECONDS} seconds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw ->
                        text = raw.filter { it.isDigit() }.take(5)
                    },
                    label = { Text("Seconds") },
                    singleLine = true,
                    isError = text.isNotEmpty() && !valid,
                    supportingText = if (text.isNotEmpty() && !valid) {
                        { Text("Must be between 30 and 7200 seconds.") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (parsed != null) onConfirm(parsed) },
                enabled = valid,
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
