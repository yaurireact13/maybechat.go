package pe.yapevoice.business.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import pe.yapevoice.business.ui.guide.GuideScreen
import pe.yapevoice.business.ui.history.HistoryScreen
import pe.yapevoice.business.ui.home.HomeScreen
import pe.yapevoice.business.ui.settings.LabScreen
import pe.yapevoice.business.ui.settings.SettingsScreen
import pe.yapevoice.business.ui.stats.StatsScreen

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Inicio", Icons.Rounded.Home),
    HISTORY("history", "Historial", Icons.Rounded.History),
    STATS("stats", "Resumen", Icons.Rounded.BarChart),
    SETTINGS("settings", "Ajustes", Icons.Rounded.Settings),
}

private const val ROUTE_GUIDE = "guide"
private const val ROUTE_LAB = "lab"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = Tab.entries.any { it.route == route }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.goTopLevel(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { inner ->
        // En tabletas y horizontal el contenido se limita a un ancho cómodo de lectura y se centra.
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().padding(bottom = inner.calculateBottomPadding()),
            contentAlignment = androidx.compose.ui.Alignment.TopCenter,
        ) {
        NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    onOpenHistory = { nav.goTopLevel(Tab.HISTORY.route) },
                    onOpenSettings = { nav.goTopLevel(Tab.SETTINGS.route) },
                    onOpenGuide = { nav.navigate(ROUTE_GUIDE) },
                )
            }
            composable(Tab.HISTORY.route) { HistoryScreen() }
            composable(Tab.STATS.route) { StatsScreen() }
            composable(Tab.SETTINGS.route) {
                SettingsScreen(onOpenGuide = { nav.navigate(ROUTE_GUIDE) }, onOpenLab = { nav.navigate(ROUTE_LAB) })
            }
            composable(ROUTE_GUIDE) {
                GuideScreen(onBack = { nav.popBackStack() }, onOpenSettings = { nav.goTopLevel(Tab.SETTINGS.route) })
            }
            composable(ROUTE_LAB) { LabScreen(onBack = { nav.popBackStack() }) }
        }
        }
    }
}

private fun NavHostController.goTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
