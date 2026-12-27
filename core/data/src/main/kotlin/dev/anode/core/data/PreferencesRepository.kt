package dev.anode.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.anode.core.engine.CalibrationConfig
import dev.anode.core.engine.CellTopologyMode
import dev.anode.core.engine.PolarityMode
import dev.anode.core.engine.ResetTriggerMode
import dev.anode.core.engine.UnitScaleMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "anode_preferences")

data class AnodePreferences(
    // Auto-reset & Calibration
    val resetTargetPercent: Int = 100,
    val resetTriggerMode: ResetTriggerMode = ResetTriggerMode.ON_UNPLUG_AT_TARGET,
    val designCapacityOverrideMah: Int? = null,
    val cellTopologyMode: CellTopologyMode = CellTopologyMode.AUTO,
    val polarityMode: PolarityMode = PolarityMode.AUTO,
    val unitScaleMode: UnitScaleMode = UnitScaleMode.AUTO,
    val minDeltaSocForCapacityLearning: Int = 25,

    // Sampling & Service
    val pollingIntervalSeconds: Int = 3,
    val showPersistentNotification: Boolean = true,
    val detailedNotification: Boolean = false,

    // Theme & Layout Customization
    val dynamicColor: Boolean = true,
    val amoledBlack: Boolean = false,
    val useFloatingDockBar: Boolean = true,
    val useFahrenheit: Boolean = false,
    val expandRawStatsByDefault: Boolean = false,
    val showScreenOnSection: Boolean = true,
    val showScreenOffSection: Boolean = true,
    val showComponentsSection: Boolean = true,
    val showRawStatsSection: Boolean = true,

    // Alerts
    val highTempAlertC: Int = 43,
    val highTempAlertEnabled: Boolean = false,
    val chargeTargetAlertEnabled: Boolean = false,
    val chargeTargetAlertPercent: Int = 80,
) {
    fun toCalibrationConfig() = CalibrationConfig(
        designCapacityMahOverride = designCapacityOverrideMah,
        cellTopologyMode = cellTopologyMode,
        polarityMode = polarityMode,
        unitScaleMode = unitScaleMode,
        resetTargetPercent = resetTargetPercent,
        resetTriggerMode = resetTriggerMode,
        minDeltaSocForCapacityLearning = minDeltaSocForCapacityLearning,
    )
}

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val RESET_TARGET = intPreferencesKey("reset_target_percent")
        val RESET_MODE = stringPreferencesKey("reset_trigger_mode")
        val DESIGN_OVERRIDE = intPreferencesKey("design_capacity_override")
        val TOPOLOGY_MODE = stringPreferencesKey("cell_topology_mode")
        val POLARITY_MODE = stringPreferencesKey("polarity_mode")
        val UNIT_SCALE_MODE = stringPreferencesKey("unit_scale_mode")
        val MIN_DELTA_SOC = intPreferencesKey("min_delta_soc_learning")
        val POLLING_SEC = intPreferencesKey("polling_interval_seconds")
        val PERSISTENT_NOTIF = booleanPreferencesKey("show_persistent_notification")
        val DETAILED_NOTIF = booleanPreferencesKey("detailed_notification")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val FLOATING_DOCK = booleanPreferencesKey("use_floating_dock_bar")
        val FAHRENHEIT = booleanPreferencesKey("use_fahrenheit")
        val EXPAND_RAW = booleanPreferencesKey("expand_raw_stats_default")
        val SHOW_SCREEN_ON = booleanPreferencesKey("show_screen_on")
        val SHOW_SCREEN_OFF = booleanPreferencesKey("show_screen_off")
        val SHOW_COMPONENTS = booleanPreferencesKey("show_components")
        val SHOW_RAW = booleanPreferencesKey("show_raw_stats")
        val HIGH_TEMP_C = intPreferencesKey("high_temp_alert_c")
        val HIGH_TEMP_ENABLED = booleanPreferencesKey("high_temp_alert_enabled")
        val CHARGE_ALERT_ENABLED = booleanPreferencesKey("charge_target_alert_enabled")
        val CHARGE_ALERT_PCT = intPreferencesKey("charge_target_alert_pct")
    }

    val preferences: Flow<AnodePreferences> = context.dataStore.data.map { p ->
        val designRaw = p[Keys.DESIGN_OVERRIDE] ?: 0
        AnodePreferences(
            resetTargetPercent = (p[Keys.RESET_TARGET] ?: 100).coerceIn(70, 100),
            resetTriggerMode = runCatching {
                ResetTriggerMode.valueOf(p[Keys.RESET_MODE] ?: ResetTriggerMode.ON_UNPLUG_AT_TARGET.name)
            }.getOrDefault(ResetTriggerMode.ON_UNPLUG_AT_TARGET),
            designCapacityOverrideMah = if (designRaw > 0) designRaw else null,
            cellTopologyMode = runCatching {
                CellTopologyMode.valueOf(p[Keys.TOPOLOGY_MODE] ?: CellTopologyMode.AUTO.name)
            }.getOrDefault(CellTopologyMode.AUTO),
            polarityMode = runCatching {
                PolarityMode.valueOf(p[Keys.POLARITY_MODE] ?: PolarityMode.AUTO.name)
            }.getOrDefault(PolarityMode.AUTO),
            unitScaleMode = runCatching {
                UnitScaleMode.valueOf(p[Keys.UNIT_SCALE_MODE] ?: UnitScaleMode.AUTO.name)
            }.getOrDefault(UnitScaleMode.AUTO),
            minDeltaSocForCapacityLearning = (p[Keys.MIN_DELTA_SOC] ?: 25).coerceIn(10, 60),
            pollingIntervalSeconds = (p[Keys.POLLING_SEC] ?: 3).coerceIn(1, 30),
            showPersistentNotification = p[Keys.PERSISTENT_NOTIF] ?: true,
            detailedNotification = p[Keys.DETAILED_NOTIF] ?: false,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: true,
            amoledBlack = p[Keys.AMOLED_BLACK] ?: false,
            useFloatingDockBar = p[Keys.FLOATING_DOCK] ?: true,
            useFahrenheit = p[Keys.FAHRENHEIT] ?: false,
            expandRawStatsByDefault = p[Keys.EXPAND_RAW] ?: false,
            showScreenOnSection = p[Keys.SHOW_SCREEN_ON] ?: true,
            showScreenOffSection = p[Keys.SHOW_SCREEN_OFF] ?: true,
            showComponentsSection = p[Keys.SHOW_COMPONENTS] ?: true,
            showRawStatsSection = p[Keys.SHOW_RAW] ?: true,
            highTempAlertC = p[Keys.HIGH_TEMP_C] ?: 43,
            highTempAlertEnabled = p[Keys.HIGH_TEMP_ENABLED] ?: false,
            chargeTargetAlertEnabled = p[Keys.CHARGE_ALERT_ENABLED] ?: false,
            chargeTargetAlertPercent = p[Keys.CHARGE_ALERT_PCT] ?: 80,
        )
    }

    suspend fun update(transform: (AnodePreferences) -> AnodePreferences) {
        context.dataStore.edit { prefs ->
            val current = AnodePreferences(
                resetTargetPercent = prefs[Keys.RESET_TARGET] ?: 100,
                resetTriggerMode = runCatching {
                    ResetTriggerMode.valueOf(prefs[Keys.RESET_MODE] ?: ResetTriggerMode.ON_UNPLUG_AT_TARGET.name)
                }.getOrDefault(ResetTriggerMode.ON_UNPLUG_AT_TARGET),
                designCapacityOverrideMah = (prefs[Keys.DESIGN_OVERRIDE] ?: 0).takeIf { it > 0 },
                cellTopologyMode = runCatching {
                    CellTopologyMode.valueOf(prefs[Keys.TOPOLOGY_MODE] ?: CellTopologyMode.AUTO.name)
                }.getOrDefault(CellTopologyMode.AUTO),
                polarityMode = runCatching {
                    PolarityMode.valueOf(prefs[Keys.POLARITY_MODE] ?: PolarityMode.AUTO.name)
                }.getOrDefault(PolarityMode.AUTO),
                unitScaleMode = runCatching {
                    UnitScaleMode.valueOf(prefs[Keys.UNIT_SCALE_MODE] ?: UnitScaleMode.AUTO.name)
                }.getOrDefault(UnitScaleMode.AUTO),
                minDeltaSocForCapacityLearning = prefs[Keys.MIN_DELTA_SOC] ?: 25,
                pollingIntervalSeconds = prefs[Keys.POLLING_SEC] ?: 3,
                showPersistentNotification = prefs[Keys.PERSISTENT_NOTIF] ?: true,
                detailedNotification = prefs[Keys.DETAILED_NOTIF] ?: false,
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
                amoledBlack = prefs[Keys.AMOLED_BLACK] ?: false,
                useFloatingDockBar = prefs[Keys.FLOATING_DOCK] ?: true,
                useFahrenheit = prefs[Keys.FAHRENHEIT] ?: false,
                expandRawStatsByDefault = prefs[Keys.EXPAND_RAW] ?: false,
                showScreenOnSection = prefs[Keys.SHOW_SCREEN_ON] ?: true,
                showScreenOffSection = prefs[Keys.SHOW_SCREEN_OFF] ?: true,
                showComponentsSection = prefs[Keys.SHOW_COMPONENTS] ?: true,
                showRawStatsSection = prefs[Keys.SHOW_RAW] ?: true,
                highTempAlertC = prefs[Keys.HIGH_TEMP_C] ?: 43,
                highTempAlertEnabled = prefs[Keys.HIGH_TEMP_ENABLED] ?: false,
                chargeTargetAlertEnabled = prefs[Keys.CHARGE_ALERT_ENABLED] ?: false,
                chargeTargetAlertPercent = prefs[Keys.CHARGE_ALERT_PCT] ?: 80,
            )
            val next = transform(current)
            prefs[Keys.RESET_TARGET] = next.resetTargetPercent
            prefs[Keys.RESET_MODE] = next.resetTriggerMode.name
            prefs[Keys.DESIGN_OVERRIDE] = next.designCapacityOverrideMah ?: 0
            prefs[Keys.TOPOLOGY_MODE] = next.cellTopologyMode.name
            prefs[Keys.POLARITY_MODE] = next.polarityMode.name
            prefs[Keys.UNIT_SCALE_MODE] = next.unitScaleMode.name
            prefs[Keys.MIN_DELTA_SOC] = next.minDeltaSocForCapacityLearning
            prefs[Keys.POLLING_SEC] = next.pollingIntervalSeconds
            prefs[Keys.PERSISTENT_NOTIF] = next.showPersistentNotification
            prefs[Keys.DETAILED_NOTIF] = next.detailedNotification
            prefs[Keys.DYNAMIC_COLOR] = next.dynamicColor
            prefs[Keys.AMOLED_BLACK] = next.amoledBlack
            prefs[Keys.FLOATING_DOCK] = next.useFloatingDockBar
            prefs[Keys.FAHRENHEIT] = next.useFahrenheit
            prefs[Keys.EXPAND_RAW] = next.expandRawStatsByDefault
            prefs[Keys.SHOW_SCREEN_ON] = next.showScreenOnSection
            prefs[Keys.SHOW_SCREEN_OFF] = next.showScreenOffSection
            prefs[Keys.SHOW_COMPONENTS] = next.showComponentsSection
            prefs[Keys.SHOW_RAW] = next.showRawStatsSection
            prefs[Keys.HIGH_TEMP_C] = next.highTempAlertC
            prefs[Keys.HIGH_TEMP_ENABLED] = next.highTempAlertEnabled
            prefs[Keys.CHARGE_ALERT_ENABLED] = next.chargeTargetAlertEnabled
            prefs[Keys.CHARGE_ALERT_PCT] = next.chargeTargetAlertPercent
        }
    }
}
