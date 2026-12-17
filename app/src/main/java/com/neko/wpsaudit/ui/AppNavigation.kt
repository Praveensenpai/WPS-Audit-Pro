package com.neko.wpsaudit.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.neko.wpsaudit.AppContainer
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class SetupRoute(val bssid: String)

@Serializable
data class AuditRoute(val auditId: Long)

@Serializable
data class BruteForceRoute(val bssid: String)

@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
    ) {
        composable<HomeRoute> {
            HomeScreen(
                container = container,
                onOpenRouter = { bssid ->
                    navController.navigate(SetupRoute(bssid))
                },
                onOpenAudit = { auditId ->
                    navController.navigate(AuditRoute(auditId))
                },
            )
        }
        composable<SetupRoute> { entry ->
            val route = entry.toRoute<SetupRoute>()
            SetupScreen(
                container = container,
                bssid = route.bssid,
                onBack = { navController.popBackStack() },
                onOpenAudit = { auditId ->
                    navController.navigate(AuditRoute(auditId)) {
                        popUpTo<HomeRoute>()
                    }
                },
                onStartBruteForce = { bssid ->
                    navController.navigate(BruteForceRoute(bssid)) {
                        popUpTo<HomeRoute>()
                    }
                },
            )
        }
        composable<AuditRoute> { entry ->
            val route = entry.toRoute<AuditRoute>()
            AuditScreen(
                container = container,
                auditId = route.auditId,
                onBack = { navController.popBackStack() },
            )
        }
        composable<BruteForceRoute> { entry ->
            val route = entry.toRoute<BruteForceRoute>()
            BruteForceAuditScreen(
                container = container,
                bssid = route.bssid,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
