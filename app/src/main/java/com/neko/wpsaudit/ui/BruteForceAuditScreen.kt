package com.neko.wpsaudit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.core.util.BruteForceAttemptStatus
import com.neko.wpsaudit.core.util.BruteForceSessionStatus
import com.neko.wpsaudit.core.util.PinDatasetLoader
import com.neko.wpsaudit.core.util.TimeFormat
import com.neko.wpsaudit.ui.components.AppTopBar
import com.neko.wpsaudit.ui.components.InfoBanner
import com.neko.wpsaudit.ui.components.KeyValueRow
import com.neko.wpsaudit.ui.components.SectionCard
import com.neko.wpsaudit.ui.components.StatusPill

@Composable
fun BruteForceAuditScreen(
    container: AppContainer,
    bssid: String,
    onBack: () -> Unit,
) {
    val viewModel: BruteForceViewModel = viewModel(
        key = "bruteforce-$bssid",
        factory = WpsViewModelFactory(container, bssid = bssid),
    )
    val session by viewModel.session.collectAsStateWithLifecycle()
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()

    val totalPinCount = remember { PinDatasetLoader.totalPinCount(container.context) }
    val progress = if (totalPinCount > 0) (session?.currentPinIndex ?: 0).toFloat() / totalPinCount else 0f

    val statusPill = when (session?.status) {
        BruteForceSessionStatus.IDLE.name -> StatusPill("IDLE", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        BruteForceSessionStatus.RUNNING.name -> StatusPill("RUNNING", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        BruteForceSessionStatus.LOCKED.name -> StatusPill("LOCKED", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        BruteForceSessionStatus.COOLDOWN_EXPIRED.name -> StatusPill("COOLDOWN EXPIRED", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        BruteForceSessionStatus.SUCCESS.name -> StatusPill("SUCCESS", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        BruteForceSessionStatus.STOPPED.name -> StatusPill("STOPPED", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        BruteForceSessionStatus.INTERRUPTED.name -> StatusPill("INTERRUPTED", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        else -> StatusPill("UNKNOWN", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    val canResume = session != null &&
        listOf(
            BruteForceSessionStatus.LOCKED.name,
            BruteForceSessionStatus.COOLDOWN_EXPIRED.name,
            BruteForceSessionStatus.INTERRUPTED.name,
            BruteForceSessionStatus.IDLE.name,
        ).contains(session?.status) &&
        session?.status != BruteForceSessionStatus.SUCCESS.name

    val isRunning = session?.status == BruteForceSessionStatus.RUNNING.name
    val remaining = (totalPinCount - (session?.currentPinIndex ?: 0)).coerceAtLeast(0)
    val nowMs = System.currentTimeMillis()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = "Brute force audit",
                subtitle = session?.ssid ?: bssid,
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (session == null) {
                InfoBanner(
                    title = "No session",
                    body = "No brute force session exists for this router. Start one from the setup screen.",
                    icon = Icons.Rounded.Info,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            session?.let { currentSession ->
                SectionCard(title = "Session status", icon = Icons.Rounded.Timer) {
                    statusPill
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${currentSession.pinsSucceeded + currentSession.pinsFailed} / $totalPinCount",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "PINs tested · ${currentSession.pinsSucceeded} succeeded · ${currentSession.pinsFailed} failed",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = remaining.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "remaining",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    KeyValueRow("Progress", "${(progress * 100).toInt()}%")
                    Spacer(modifier = Modifier.height(8.dp))
                    CircularProgressIndicator(
                        progress = progress,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                }

                if (currentSession.successPin != null) {
                    SectionCard(title = "Successful PIN recovered", icon = Icons.Rounded.CheckCircle) {
                        Column {
                            Text(
                                text = "PIN: ${currentSession.successPin}",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "BSSID: ${currentSession.bssid}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            currentSession.successAtMs?.let { successAtMs ->
                                Text(
                                    text = "Recovered at: ${TimeFormat.formatDateTime(successAtMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                SectionCard(title = "Controls", icon = Icons.Rounded.Info) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isRunning) {
                            Button(
                                onClick = { viewModel.stop() },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.width(19.dp).height(19.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Stop")
                            }
                        } else if (canResume) {
                            Button(
                                onClick = { viewModel.resume() },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.width(19.dp).height(19.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Resume")
                            }
                        } else {
                            OutlinedButton(
                                onClick = {},
                                enabled = false,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text("No action available") }
                        }
                        TextButton(
                            onClick = { viewModel.deleteSession() },
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Delete session", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                if (currentSession.cooldownUntilMs != null && currentSession.cooldownUntilMs!! > nowMs) {
                    InfoBanner(
                        title = "Cooldown active · ${TimeFormat.formatCountdown(currentSession.cooldownUntilMs!! - nowMs)} remaining",
                        body = "Brute force is paused due to router lockout/cooldown. Resume only after expiry with explicit approval.",
                        icon = Icons.Rounded.Timer,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }

                SectionCard(title = "Attempt history (recent)", icon = Icons.Rounded.History) {
                    val recent = attempts.takeLast(20).reversed()
                    if (recent.isEmpty()) {
                        Text(
                            text = "No attempts yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        recent.forEach { attempt ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#${attempt.sequenceIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(32.dp),
                                )
                                Text(
                                    text = attempt.pin,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                val pill = when (attempt.status) {
                                    BruteForceAttemptStatus.SUCCESS.name -> StatusPill("SUCCESS", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                                    BruteForceAttemptStatus.FAILED_LOCKOUT.name -> StatusPill("LOCKOUT", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                    BruteForceAttemptStatus.FAILED.name -> StatusPill("FAILED", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    BruteForceAttemptStatus.TESTED.name -> StatusPill("TESTED", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                    else -> StatusPill(attempt.status, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                pill
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        }
                    }
                }
            }
        }
    }
}
