package dev.anode.feature.stats

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.anode.core.data.AnodePreferences
import dev.anode.core.design.Formatters
import dev.anode.core.design.MetricRow
import dev.anode.core.design.SectionHeader
import dev.anode.core.design.TonalGroupCard
import dev.anode.core.engine.BatteryRunStats
import dev.anode.core.engine.CalibratedTelemetry
import dev.anode.core.telemetry.ComponentPowerEntry
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsScreen(
    telemetry: CalibratedTelemetry?,
    activeRun: BatteryRunStats?,
    lastCompletedRun: BatteryRunStats?,
    components: List<ComponentPowerEntry>,
    prefs: AnodePreferences,
    contentPadding: PaddingValues,
) {
    var selectedRunTab by remember { mutableIntStateOf(0) } // 0 = Current, 1 = Last Run
    var rawStatsExpanded by remember(prefs.expandRawStatsByDefault) {
        mutableStateOf(prefs.expandRawStatsByDefault)
    }
    var componentsExpanded by remember { mutableStateOf(true) }

    val displayedRun = if (selectedRunTab == 0) activeRun else (lastCompletedRun ?: activeRun)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero Live Telemetry Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val level = telemetry?.levelPercent ?: displayedRun?.currentLevelPercent ?: 0
                    val statusLabel = when {
                        telemetry?.isFull == true -> "Full"
                        telemetry?.isCharging == true -> "Charging (${telemetry.plugType.name})"
                        else -> "Discharging"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column {
                            Text(
                                text = "$level%",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        if (telemetry != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = String.format(Locale.US, "%+.2f W", telemetry.powerWatts),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "${String.format(Locale.US, "%+.0f", telemetry.currentMa)} mA · ${telemetry.packVoltageMv} mV · ${Formatters.temp(telemetry.temperatureC, prefs.useFahrenheit)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }

                    LinearWavyProgressIndicator(
                        progress = { (level / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f),
                    )
                }
            }
        }

        // Current Run vs Last Run Switcher
        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedRunTab == 0,
                    onClick = { selectedRunTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text("Current Run")
                }
                SegmentedButton(
                    selected = selectedRunTab == 1,
                    onClick = { selectedRunTab = 1 },
                    enabled = lastCompletedRun != null,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text("Last Run")
                }
            }
        }

        if (displayedRun != null) {
            // SCREEN ON
            if (prefs.showScreenOnSection) {
                item { SectionHeader(title = "SCREEN ON") }
                item {
                    TonalGroupCard {
                        MetricRow("Duration", Formatters.duration(displayedRun.screenOnDurationMs))
                        MetricRow("Battery drained", "${displayedRun.screenOnDrainedPercent.toInt()}%")
                        MetricRow(
                            "Active drain",
                            "${Formatters.percent(displayedRun.activeDrainPercentPerHour)} per hour",
                        )
                    }
                }
            }

            // SCREEN OFF
            if (prefs.showScreenOffSection) {
                item { SectionHeader(title = "SCREEN OFF") }
                item {
                    TonalGroupCard {
                        MetricRow("Duration", Formatters.duration(displayedRun.screenOffDurationMs))
                        MetricRow("Battery drained", "${displayedRun.screenOffDrainedPercent.toInt()}%")
                        MetricRow(
                            "Deep sleep",
                            "${Formatters.duration(displayedRun.deepSleepDurationMs)} (${Formatters.percent(displayedRun.deepSleepPercentOfScreenOff)})",
                        )
                        MetricRow(
                            "Awake",
                            "${Formatters.duration(displayedRun.screenOffAwakeMs)} (${Formatters.percent(displayedRun.screenOffAwakePercent)})",
                        )
                        MetricRow(
                            "Idle drain",
                            "${Formatters.percent(displayedRun.idleDrainPercentPerHour)} per hour",
                        )
                    }
                }
            }

            // COMPONENTS ESTIMATED POWER USE
            if (prefs.showComponentsSection) {
                item {
                    SectionHeader(
                        title = "COMPONENTS ESTIMATED POWER USE",
                        modifier = Modifier.clickable { componentsExpanded = !componentsExpanded },
                        trailing = {
                            Icon(
                                imageVector = if (componentsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                }
                item {
                    AnimatedVisibility(visible = componentsExpanded) {
                        TonalGroupCard {
                            if (components.isEmpty()) {
                                MetricRow(
                                    "Screen",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.screenOnDischargeMah),
                                )
                                MetricRow(
                                    "Screen-Off / Idle",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.screenOffDischargeMah),
                                )
                                MetricRow(
                                    "Doze (Light + Deep)",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.screenDozeDischargeMah),
                                )
                                Text(
                                    text = "Grant Shizuku, Root, or ADB DUMP for full hardware component breakdown.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                components.forEach { comp ->
                                    MetricRow(
                                        comp.name,
                                        String.format(
                                            Locale.US,
                                            "%.1f mAh (%.1f%%)",
                                            comp.powerMah,
                                            comp.percentOfTotal,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // RAW STATS SINCE LAST CHARGE
            if (prefs.showRawStatsSection) {
                item {
                    SectionHeader(
                        title = "RAW STATS SINCE LAST CHARGE",
                        modifier = Modifier.clickable { rawStatsExpanded = !rawStatsExpanded },
                        trailing = {
                            Icon(
                                imageVector = if (rawStatsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                }
                item {
                    TonalGroupCard {
                        val totalRt = displayedRun.totalRunTimeRealtimeMs.coerceAtLeast(1L)
                        val batRtPct = (displayedRun.timeOnBatteryRealtimeMs.toDouble() / totalRt) * 100.0
                        val batUpPct = (displayedRun.timeOnBatteryUptimeMs.toDouble() / totalRt) * 100.0
                        val offRtPct = (displayedRun.screenOffDurationMs.toDouble() / totalRt) * 100.0
                        val offUpPct = (displayedRun.screenOffUptimeMs.toDouble() / totalRt) * 100.0
                        val dozePct = (displayedRun.screenDozeDurationMs.toDouble() / totalRt) * 100.0
                        val onRtPct = (displayedRun.screenOnDurationMs.toDouble() / totalRt) * 100.0
                        val lightDozePct = (displayedRun.lightDozeDurationMs.toDouble() / totalRt) * 100.0
                        val deepDozePct = (displayedRun.deepDozeDurationMs.toDouble() / totalRt) * 100.0

                        MetricRow(
                            "Last learned battery capacity",
                            "${displayedRun.learnedCapacityMahInRun ?: lastCompletedRun?.learnedCapacityMahInRun ?: 0} mAh",
                        )
                        MetricRow(
                            "Time on battery",
                            "${Formatters.duration(displayedRun.timeOnBatteryRealtimeMs)} (${Formatters.percent(batRtPct, 1)}) realtime",
                            subValue = "${Formatters.duration(displayedRun.timeOnBatteryUptimeMs)} (${Formatters.percent(batUpPct, 1)}) uptime",
                        )
                        MetricRow(
                            "Battery time remaining",
                            Formatters.duration(displayedRun.estimatedRemainingMs),
                        )
                        MetricRow(
                            "Discharge",
                            String.format(Locale.US, "%.0f mAh", abs(displayedRun.totalDischargeMah)),
                        )
                        MetricRow(
                            "Mean doze discharge",
                            "${Formatters.percent(displayedRun.meanDozeDischargePercentPerHour)} per hour",
                        )

                        AnimatedVisibility(visible = rawStatsExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Spacer(modifier = Modifier.height(2.dp))
                                MetricRow(
                                    "Time on battery screen off",
                                    "${Formatters.duration(displayedRun.screenOffDurationMs)} (${Formatters.percent(offRtPct, 1)}) realtime",
                                    subValue = "${Formatters.duration(displayedRun.screenOffUptimeMs)} (${Formatters.percent(offUpPct, 1)}) uptime",
                                )
                                MetricRow(
                                    "Time on battery screen doze",
                                    "${Formatters.duration(displayedRun.screenDozeDurationMs)} (${Formatters.percent(dozePct, 1)})",
                                )
                                MetricRow(
                                    "Total run time",
                                    "${Formatters.duration(displayedRun.totalRunTimeRealtimeMs)} realtime",
                                    subValue = "${Formatters.duration(displayedRun.totalRunTimeUptimeMs)} uptime",
                                )
                                MetricRow(
                                    "Screen off discharge",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.screenOffDischargeMah),
                                )
                                MetricRow(
                                    "Screen doze discharge",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.screenDozeDischargeMah),
                                )
                                MetricRow(
                                    "Screen on discharge",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.screenOnDischargeMah),
                                )
                                MetricRow(
                                    "Device light doze discharge",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.lightDozeDischargeMah),
                                )
                                MetricRow(
                                    "Device deep doze discharge",
                                    String.format(Locale.US, "%.1f mAh", displayedRun.deepDozeDischargeMah),
                                )
                                MetricRow(
                                    "Start clock time",
                                    Formatters.clockTime(displayedRun.startWallClockMs),
                                )
                                MetricRow(
                                    "Screen on",
                                    "${Formatters.duration(displayedRun.screenOnDurationMs)} (${Formatters.percent(onRtPct, 1)}) ${displayedRun.screenOnCount}x, Interactive",
                                )
                                MetricRow(
                                    "Device light idling",
                                    "${Formatters.duration(displayedRun.lightDozeDurationMs)} (${Formatters.percent(lightDozePct, 1)}) ${displayedRun.lightDozeCount}x",
                                )
                                MetricRow(
                                    "Idle mode light time",
                                    "${Formatters.duration(displayedRun.lightDozeDurationMs)} (${Formatters.percent(lightDozePct, 1)}) ${displayedRun.lightDozeCount}x",
                                    subValue = "longest ${Formatters.duration(displayedRun.longestLightDozeMs)}",
                                )
                                MetricRow(
                                    "Device full idling",
                                    "${Formatters.duration(displayedRun.deepDozeDurationMs)} (${Formatters.percent(deepDozePct, 1)}) ${displayedRun.deepDozeCount}x",
                                )
                                MetricRow(
                                    "Idle mode full time",
                                    "${Formatters.duration(displayedRun.deepDozeDurationMs)} (${Formatters.percent(deepDozePct, 1)}) ${displayedRun.deepDozeCount}x",
                                    subValue = "longest ${Formatters.duration(displayedRun.longestDeepDozeMs)}",
                                )
                                MetricRow(
                                    "Connectivity changes",
                                    "${displayedRun.connectivityChanges}",
                                )
                                MetricRow(
                                    "Total full wakelock time",
                                    Formatters.duration(displayedRun.totalFullWakelockMs),
                                )
                                MetricRow(
                                    "Total partial wakelock time",
                                    Formatters.duration(displayedRun.totalPartialWakelockMs),
                                )
                                MetricRow(
                                    "Total WiFi Multicast wakelock Count",
                                    "${displayedRun.wifiMulticastWakelockCount}",
                                )
                                MetricRow(
                                    "Total WiFi Multicast wakelock time",
                                    Formatters.duration(displayedRun.wifiMulticastWakelockMs),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
