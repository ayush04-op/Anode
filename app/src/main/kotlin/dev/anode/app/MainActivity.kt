package dev.anode.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.anode.core.design.AnodeTheme
import dev.anode.feature.apps.AppsScreen
import dev.anode.feature.health.HealthScreen
import dev.anode.feature.options.OptionsScreen
import dev.anode.feature.stats.StatsScreen
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private enum class AnodeTab(
    val label: String,
    val icon: ImageVector,
) {
    STATS("Stats", Icons.Rounded.BatteryChargingFull),
    HEALTH("Health", Icons.Rounded.FavoriteBorder),
    APPS("Apps", Icons.Rounded.Apps),
    OPTIONS("Options", Icons.Rounded.Tune),
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AnodeViewModel = viewModel()
            val prefs by vm.preferences.collectAsStateWithLifecycle()
            val telemetry by vm.liveTelemetry.collectAsStateWithLifecycle()
            val activeRun by vm.activeRun.collectAsStateWithLifecycle()
            val lastRun by vm.lastCompletedRun.collectAsStateWithLifecycle()
            val health by vm.healthSummary.collectAsStateWithLifecycle()
            val apps by vm.apps.collectAsStateWithLifecycle()
            val components by vm.components.collectAsStateWithLifecycle()

            var currentTab by remember { mutableStateOf(AnodeTab.STATS) }

            AnodeTheme(
                dynamicColor = prefs.dynamicColor,
                amoledBlack = prefs.amoledBlack,
            ) {
                AnodeRootScaffold(
                    currentTab = currentTab,
                    onSelectTab = { tab ->
                        currentTab = tab
                        if (tab == AnodeTab.APPS || tab == AnodeTab.STATS) {
                            vm.refreshAppAndComponentStats()
                        }
                    },
                    useFloatingDock = prefs.useFloatingDockBar,
                ) { padding ->
                    when (currentTab) {
                        AnodeTab.STATS -> StatsScreen(
                            telemetry = telemetry,
                            activeRun = activeRun,
                            lastCompletedRun = lastRun,
                            components = components,
                            prefs = prefs,
                            contentPadding = padding,
                        )
                        AnodeTab.HEALTH -> HealthScreen(
                            health = health,
                            telemetry = telemetry,
                            activeRun = activeRun,
                            lastCompletedRun = lastRun,
                            prefs = prefs,
                            contentPadding = padding,
                        )
                        AnodeTab.APPS -> AppsScreen(
                            apps = apps,
                            hasUsageAccess = vm.hasUsageAccess(),
                            onRequestUsageAccess = {
                                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            },
                            onRefresh = { vm.refreshAppAndComponentStats() },
                            contentPadding = padding,
                        )
                        AnodeTab.OPTIONS -> OptionsScreen(
                            prefs = prefs,
                            onUpdatePrefs = { vm.updatePreferences(it) },
                            onManualResetRun = { vm.manualResetRun() },
                            onExportJson = {
                                val payload = Json { prettyPrint = true }.encodeToString(
                                    activeRun ?: return@OptionsScreen,
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_TEXT, payload)
                                }
                                startActivity(Intent.createChooser(share, "Export Anode Stats"))
                            },
                            contentPadding = padding,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnodeRootScaffold(
    currentTab: AnodeTab,
    onSelectTab: (AnodeTab) -> Unit,
    useFloatingDock: Boolean,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "Anode",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        },
        bottomBar = {
            if (!useFloatingDock) {
                NavigationBar {
                    AnodeTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { onSelectTab(tab) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val effectivePadding = if (useFloatingDock) {
                PaddingValues(
                    top = innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding() + 88.dp,
                )
            } else {
                innerPadding
            }
            content(effectivePadding)

            if (useFloatingDock) {
                FloatingDockBar(
                    currentTab = currentTab,
                    onSelectTab = onSelectTab,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun FloatingDockBar(
    currentTab: AnodeTab,
    onSelectTab: (AnodeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnodeTab.entries.forEach { tab ->
                val selected = currentTab == tab
                Surface(
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(24.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        if (selected) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
