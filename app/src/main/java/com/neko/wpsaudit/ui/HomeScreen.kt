package com.neko.wpsaudit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.neko.wpsaudit.AppContainer
import com.neko.wpsaudit.core.util.AuditState
import com.neko.wpsaudit.core.util.toAuditState
import com.neko.wpsaudit.ui.components.AppTopBar

private data class HomeTab(val label: String, val icon: ImageVector)

private val HOME_TABS = listOf(
    HomeTab("Networks", Icons.Rounded.Wifi),
    HomeTab("Audits", Icons.Rounded.History),
    HomeTab("Settings", Icons.Rounded.Settings),
)

@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenRouter: (String) -> Unit,
    onOpenAudit: (Long) -> Unit,
) {
    val homeViewModel: HomeViewModel = viewModel(factory = WpsViewModelFactory(container))
    val settingsViewModel: SettingsViewModel = viewModel(factory = WpsViewModelFactory(container))
    val audits by homeViewModel.audits.collectAsStateWithLifecycle()
    val scanning by homeViewModel.scanning.collectAsStateWithLifecycle()
    val nowMs by homeViewModel.nowMs.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val resumableByBssid = remember(audits) {
        audits
            .filter {
                val state = it.state.toAuditState()
                state == AuditState.RUNNING || state == AuditState.LOCKED ||
                    state == AuditState.COOLDOWN_EXPIRED || state == AuditState.INTERRUPTED
            }
            .groupBy { it.bssid }
            .mapValues { (_, list) -> list.maxByOrNull { it.createdAtMs }!! }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            AppTopBar(
                title = HOME_TABS[selectedTab].label,
                subtitle = when (selectedTab) {
                    0 -> "Authorized WPS security auditing"
                    1 -> "Persistent outcomes, attempts & reports"
                    else -> "Defaults, privacy & safety boundaries"
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { homeViewModel.scanNetworks() }, enabled = !scanning) {
                            if (scanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(19.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Scan networks",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                HOME_TABS.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> NetworksTab(
                    viewModel = homeViewModel,
                    resumableByBssid = resumableByBssid,
                    nowMs = nowMs,
                    onOpenRouter = onOpenRouter,
                )
                1 -> AuditsTab(
                    viewModel = homeViewModel,
                    nowMs = nowMs,
                    onOpenAudit = onOpenAudit,
                )
                else -> SettingsTab(viewModel = settingsViewModel)
            }
        }
    }
}
