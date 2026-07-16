package com.trachtrack.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.*
import com.trachtrack.app.data.Settings
import com.trachtrack.app.reminders.ReminderWorker
import com.trachtrack.app.wear.pushStatusToWatch
import kotlinx.coroutines.launch
import com.trachtrack.app.ui.screens.*
import com.trachtrack.app.ui.theme.TrachTrackTheme

data class Tab(val route: String, val label: String, val icon: ImageVector)

val TABS = listOf(
    Tab("home", "Today", Icons.Filled.Home),
    Tab("history", "History", Icons.AutoMirrored.Filled.ListAlt),
    Tab("trends", "Trends", Icons.Filled.BarChart),
    Tab("supplies", "Supplies", Icons.Filled.Inventory2),
    Tab("gobag", "Go-bag", Icons.Filled.Checklist)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Settings.get(this).remindersEnabled.value) {
            ReminderWorker.schedule(this)
        }
        // Seed/refresh the watch app's status (no-op when no watch is paired).
        lifecycleScope.launch { pushStatusToWatch(this@MainActivity) }
        setContent {
            TrachTrackTheme {
                App()
            }
        }
    }
}

@Composable
fun App(vm: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    Scaffold(
        bottomBar = {
            NavigationBar {
                val backStack by navController.currentBackStackEntryAsState()
                val current = backStack?.destination
                TABS.forEach { tab ->
                    NavigationBarItem(
                        selected = current?.hierarchy?.any { it.route == tab.route } == true,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding)
        ) {
            composable("home") { HomeScreen(vm) }
            composable("history") { HistoryScreen(vm) }
            composable("trends") { TrendsScreen(vm) }
            composable("supplies") { SuppliesScreen(vm) }
            composable("gobag") { ChecklistScreen(vm) }
        }
    }
}
