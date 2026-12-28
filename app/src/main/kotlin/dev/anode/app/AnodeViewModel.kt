package dev.anode.app

import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.anode.app.service.AnodeMonitorService
import dev.anode.core.data.AnodeDatabase
import dev.anode.core.data.AnodePreferences
import dev.anode.core.data.PreferencesRepository
import dev.anode.core.data.RunMapper
import dev.anode.core.engine.BatteryHealthSummary
import dev.anode.core.engine.BatteryRunStats
import dev.anode.core.engine.CalibratedTelemetry
import dev.anode.core.engine.CalibrationEngine
import dev.anode.core.engine.CapacityHealthCalculator
import dev.anode.core.telemetry.AndroidBatteryReader
import dev.anode.core.telemetry.AppBatteryEntry
import dev.anode.core.telemetry.AppBatteryStatsReader
import dev.anode.core.telemetry.ComponentPowerEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AnodeViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AnodeDatabase.getInstance(application)
    private val prefsRepo = PreferencesRepository(application)
    private val batteryReader = AndroidBatteryReader(application)
    private val appStatsReader = AppBatteryStatsReader(application)

    val preferences: StateFlow<AnodePreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AnodePreferences())

    val activeRun: StateFlow<BatteryRunStats?> = db.batteryRunDao()
        .observeActiveRun()
        .map { it?.let(RunMapper::fromEntity) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val lastCompletedRun: StateFlow<BatteryRunStats?> = db.batteryRunDao()
        .observeLastCompletedRun()
        .map { it?.let(RunMapper::fromEntity) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _liveTelemetry = MutableStateFlow<CalibratedTelemetry?>(null)
    val liveTelemetry: StateFlow<CalibratedTelemetry?> = _liveTelemetry

    private val _apps = MutableStateFlow<List<AppBatteryEntry>>(emptyList())
    val apps: StateFlow<List<AppBatteryEntry>> = _apps

    private val _components = MutableStateFlow<List<ComponentPowerEntry>>(emptyList())
    val components: StateFlow<List<ComponentPowerEntry>> = _components

    val healthSummary: StateFlow<BatteryHealthSummary> = combine(
        db.batteryRunDao().observeRecentObservations(),
        db.batteryRunDao().observeTotalPercentCharged(),
        lastCompletedRun,
        preferences,
    ) { observations, totalPctCharged, lastRun, prefs ->
        val raw = batteryReader.captureSnapshot()
        val designMah = CalibrationEngine.resolveDesignCapacityMah(raw, prefs.toCalibrationConfig())
        CapacityHealthCalculator.computeHealthSummary(
            designCapacityMah = designMah,
            observations = observations.map(RunMapper::toDomain),
            totalEquivalentFullCycles = totalPctCharged / 100.0,
            hardwareCycleCount = raw.hardwareCycleCount,
            hardwareFccMah = raw.sysfsBatteryFccMah ?: raw.sysfsChargeFullUah?.let { (it / 1000L).toInt() },
            hardwareSohPercent = raw.sysfsBatterySohPercent,
            lastRunCapacityMah = lastRun?.learnedCapacityMahInRun,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        BatteryHealthSummary(
            designCapacityMah = 4500,
            learnedCapacityMah = 4500,
            healthPercent = 100f,
            equivalentFullCycles = 0.0,
        ),
    )

    init {
        AnodeMonitorService.start(application)
        viewModelScope.launch {
            while (isActive) {
                val raw = batteryReader.captureSnapshot()
                _liveTelemetry.value = CalibrationEngine.calibrate(
                    raw,
                    preferences.value.toCalibrationConfig(),
                )
                delay((preferences.value.pollingIntervalSeconds * 1000L).coerceAtLeast(1000L))
            }
        }
        refreshAppAndComponentStats()
    }

    fun updatePreferences(transform: (AnodePreferences) -> AnodePreferences) {
        viewModelScope.launch { prefsRepo.update(transform) }
    }

    fun manualResetRun() {
        AnodeMonitorService.manualReset(getApplication())
    }

    fun refreshAppAndComponentStats() {
        viewModelScope.launch {
            val run = activeRun.value
            val since = run?.startWallClockMs ?: (System.currentTimeMillis() - 86_400_000L)
            val discharge = run?.totalDischargeMah ?: 0.0
            _apps.value = appStatsReader.loadAppStats(since, discharge)
            _components.value = appStatsReader.loadComponentPowerUse()
        }
    }

    fun hasUsageAccess(): Boolean {
        val context = getApplication<Application>()
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}
