package dev.anode.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.anode.core.data.AnodePreferences
import dev.anode.core.design.Formatters
import dev.anode.core.design.MetricRow
import dev.anode.core.design.SectionHeader
import dev.anode.core.design.TonalGroupCard
import dev.anode.core.engine.BatteryHealthSummary
import dev.anode.core.engine.BatteryRunStats
import dev.anode.core.engine.CalibratedTelemetry
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HealthScreen(
    health: BatteryHealthSummary,
    telemetry: CalibratedTelemetry?,
    activeRun: BatteryRunStats?,
    lastCompletedRun: BatteryRunStats?,
    prefs: AnodePreferences,
    contentPadding: PaddingValues,
) {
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
        // Battery Health Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column {
                            Text(
                                text = "Estimated Health",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f%%", health.healthPercent),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${health.learnedCapacityMah} mAh",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "of ${health.designCapacityMah} mAh design",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }

                    LinearWavyProgressIndicator(
                        progress = { (health.healthPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.16f),
                    )
                }
            }
        }

        item { SectionHeader(title = "CAPACITY & CYCLES") }
        item {
            TonalGroupCard {
                MetricRow("Designed capacity", "${health.designCapacityMah} mAh")
                MetricRow(
                    "Actual learned capacity",
                    "${health.learnedCapacityMah} mAh",
                    subValue = "Based on ${health.validSamplesCount} valid discharge windows",
                )
                MetricRow(
                    "Last run battery capacity",
                    lastCompletedRun?.learnedCapacityMahInRun?.let { "$it mAh" } ?: "Pending first full run",
                )
                health.hardwareFccMah?.let {
                    MetricRow("Hardware fuel-gauge FCC", "$it mAh")
                }
                health.hardwareSohPercent?.let {
                    MetricRow("Hardware SOH", String.format(Locale.US, "%.1f%%", it))
                }
                MetricRow(
                    "Equivalent full cycles",
                    String.format(Locale.US, "%.2f cycles", health.equivalentFullCycles),
                )
                health.hardwareCycleCount?.let {
                    MetricRow("Hardware cycle count", "$it cycles")
                }
            }
        }

        item { SectionHeader(title = "ELECTRICAL & THERMAL TELEMETRY") }
        item {
            TonalGroupCard {
                MetricRow(
                    "Cell topology",
                    if (telemetry?.isDualCell == true) "Dual-Cell (2S1P)" else "Single-Cell (1S)",
                )
                MetricRow("Technology", telemetry?.technology ?: "Li-ion")
                MetricRow("Live pack voltage", "${telemetry?.packVoltageMv ?: 0} mV")
                if (telemetry?.isDualCell == true) {
                    MetricRow("Per-cell voltage", "${telemetry.perCellVoltageMv} mV")
                }
                if (activeRun != null && activeRun.sampleCount > 0L) {
                    MetricRow(
                        "Run voltage (min / avg / max)",
                        "${activeRun.minVoltageMv} / ${activeRun.avgVoltageMv} / ${activeRun.maxVoltageMv} mV",
                    )
                    MetricRow(
                        "Run temp (min / max)",
                        "${Formatters.temp(activeRun.minTempC, prefs.useFahrenheit)} / ${Formatters.temp(activeRun.maxTempC, prefs.useFahrenheit)}",
                    )
                    MetricRow(
                        "Peak charge power",
                        String.format(Locale.US, "%.2f W", activeRun.peakChargeWatts),
                    )
                }
            }
        }
    }
}
