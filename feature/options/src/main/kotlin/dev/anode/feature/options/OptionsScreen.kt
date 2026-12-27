package dev.anode.feature.options

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.anode.core.data.AnodePreferences
import dev.anode.core.design.SectionHeader
import dev.anode.core.design.TonalGroupCard
import dev.anode.core.engine.CellTopologyMode
import dev.anode.core.engine.PolarityMode
import dev.anode.core.engine.ResetTriggerMode
import dev.anode.core.engine.UnitScaleMode

@Composable
fun OptionsScreen(
    prefs: AnodePreferences,
    onUpdatePrefs: ((AnodePreferences) -> AnodePreferences) -> Unit,
    onManualResetRun: () -> Unit,
    onExportJson: () -> Unit,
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
        item { SectionHeader(title = "AUTO-RESET & CYCLE TRACKING") }
        item {
            TonalGroupCard {
                Text(
                    text = "Reset target: ${prefs.resetTargetPercent}%",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = prefs.resetTargetPercent.toFloat(),
                    onValueChange = { v ->
                        onUpdatePrefs { it.copy(resetTargetPercent = v.toInt().coerceIn(70, 100)) }
                    },
                    valueRange = 70f..100f,
                    steps = 29,
                )
                Text(
                    text = "Reset trigger",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = prefs.resetTriggerMode == ResetTriggerMode.ON_UNPLUG_AT_TARGET,
                        onClick = { onUpdatePrefs { it.copy(resetTriggerMode = ResetTriggerMode.ON_UNPLUG_AT_TARGET) } },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("On Unplug") }
                    SegmentedButton(
                        selected = prefs.resetTriggerMode == ResetTriggerMode.IMMEDIATE_AT_TARGET,
                        onClick = { onUpdatePrefs { it.copy(resetTriggerMode = ResetTriggerMode.IMMEDIATE_AT_TARGET) } },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("Immediate") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onManualResetRun,
                        modifier = Modifier.weight(1f),
                    ) { Text("Reset Cycle Now") }
                    Button(
                        onClick = onExportJson,
                        modifier = Modifier.weight(1f),
                    ) { Text("Export JSON") }
                }
            }
        }

        item { SectionHeader(title = "TELEMETRY & CALIBRATION") }
        item {
            TonalGroupCard {
                Text(
                    text = "Screen-on sampling interval: ${prefs.pollingIntervalSeconds}s",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = prefs.pollingIntervalSeconds.toFloat(),
                    onValueChange = { v ->
                        onUpdatePrefs { it.copy(pollingIntervalSeconds = v.toInt().coerceIn(1, 15)) }
                    },
                    valueRange = 1f..15f,
                    steps = 13,
                )

                Text(
                    text = "Cell topology",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    CellTopologyMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = prefs.cellTopologyMode == mode,
                            onClick = { onUpdatePrefs { it.copy(cellTopologyMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(idx, CellTopologyMode.entries.size),
                        ) {
                            Text(
                                when (mode) {
                                    CellTopologyMode.AUTO -> "Auto"
                                    CellTopologyMode.SINGLE_CELL_1S -> "1S"
                                    CellTopologyMode.DUAL_CELL_2S -> "2S1P"
                                },
                            )
                        }
                    }
                }

                Text(
                    text = "Current polarity",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PolarityMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = prefs.polarityMode == mode,
                            onClick = { onUpdatePrefs { it.copy(polarityMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(idx, PolarityMode.entries.size),
                        ) { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    }
                }

                Text(
                    text = "Current unit scale",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    UnitScaleMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = prefs.unitScaleMode == mode,
                            onClick = { onUpdatePrefs { it.copy(unitScaleMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(idx, UnitScaleMode.entries.size),
                        ) {
                            Text(
                                when (mode) {
                                    UnitScaleMode.AUTO -> "Auto"
                                    UnitScaleMode.MICRO -> "µA"
                                    UnitScaleMode.MILLI -> "mA"
                                },
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader(title = "APPEARANCE & DOCK") }
        item {
            TonalGroupCard {
                ToggleRow(
                    title = "Floating dock bottom bar",
                    checked = prefs.useFloatingDockBar,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(useFloatingDockBar = v) } },
                )
                ToggleRow(
                    title = "Material You dynamic color",
                    checked = prefs.dynamicColor,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(dynamicColor = v) } },
                )
                ToggleRow(
                    title = "Pure AMOLED black background",
                    checked = prefs.amoledBlack,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(amoledBlack = v) } },
                )
                ToggleRow(
                    title = "Use Fahrenheit (°F)",
                    checked = prefs.useFahrenheit,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(useFahrenheit = v) } },
                )
                ToggleRow(
                    title = "Expand raw stats by default",
                    checked = prefs.expandRawStatsByDefault,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(expandRawStatsByDefault = v) } },
                )
            }
        }

        item { SectionHeader(title = "VISIBLE SECTIONS ON STATS") }
        item {
            TonalGroupCard {
                ToggleRow(
                    title = "Screen On",
                    checked = prefs.showScreenOnSection,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(showScreenOnSection = v) } },
                )
                ToggleRow(
                    title = "Screen Off",
                    checked = prefs.showScreenOffSection,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(showScreenOffSection = v) } },
                )
                ToggleRow(
                    title = "Components Estimated Power Use",
                    checked = prefs.showComponentsSection,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(showComponentsSection = v) } },
                )
                ToggleRow(
                    title = "Raw Stats Since Last Charge",
                    checked = prefs.showRawStatsSection,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(showRawStatsSection = v) } },
                )
            }
        }

        item { SectionHeader(title = "NOTIFICATIONS & ALERTS") }
        item {
            TonalGroupCard {
                ToggleRow(
                    title = "Persistent monitor notification",
                    checked = prefs.showPersistentNotification,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(showPersistentNotification = v) } },
                )
                ToggleRow(
                    title = "High temperature alert (${prefs.highTempAlertC}°C)",
                    checked = prefs.highTempAlertEnabled,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(highTempAlertEnabled = v) } },
                )
                ToggleRow(
                    title = "Charge target alert (${prefs.chargeTargetAlertPercent}%)",
                    checked = prefs.chargeTargetAlertEnabled,
                    onCheckedChange = { v -> onUpdatePrefs { it.copy(chargeTargetAlertEnabled = v) } },
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
