package dev.anode.core.engine

import kotlinx.serialization.Serializable

@Serializable
enum class ChargePlugType {
    NONE,
    AC,
    USB,
    WIRELESS,
    DOCK,
    FAST_PROPRIETARY,
}

@Serializable
enum class BatteryHealthStatus {
    GOOD,
    OVERHEAT,
    DEAD,
    OVER_VOLTAGE,
    COLD,
    UNKNOWN,
}

@Serializable
enum class PolarityMode {
    AUTO,
    NORMAL,
    INVERTED,
}

@Serializable
enum class UnitScaleMode {
    AUTO,
    MICRO,
    MILLI,
}

@Serializable
enum class CellTopologyMode {
    AUTO,
    SINGLE_CELL_1S,
    DUAL_CELL_2S,
}

@Serializable
enum class ResetTriggerMode {
    ON_UNPLUG_AT_TARGET,
    IMMEDIATE_AT_TARGET,
}

@Serializable
enum class RunEndReason {
    ACTIVE,
    CHARGED_TO_TARGET_UNPLUGGED,
    CHARGED_TO_TARGET_IMMEDIATE,
    BATTERY_DEAD,
    MANUAL_RESET,
}

@Serializable
data class CalibrationConfig(
    val designCapacityMahOverride: Int? = null,
    val cellTopologyMode: CellTopologyMode = CellTopologyMode.AUTO,
    val polarityMode: PolarityMode = PolarityMode.AUTO,
    val unitScaleMode: UnitScaleMode = UnitScaleMode.AUTO,
    val resetTargetPercent: Int = 100,
    val resetTriggerMode: ResetTriggerMode = ResetTriggerMode.ON_UNPLUG_AT_TARGET,
    val minDeltaSocForCapacityLearning: Int = 25,
)

@Serializable
data class RawBatterySnapshot(
    val timestampMs: Long,
    val elapsedRealtimeMs: Long,
    val uptimeMs: Long,
    val levelPercent: Int,
    val scale: Int = 100,
    val voltageMv: Int,
    val rawCurrentMicroOrMilli: Long,
    val chargeCounterUah: Long?,
    val temperatureDeciC: Int,
    val isCharging: Boolean,
    val isFull: Boolean,
    val plugType: ChargePlugType,
    val healthStatus: BatteryHealthStatus = BatteryHealthStatus.GOOD,
    val isScreenOn: Boolean,
    val isLightDoze: Boolean = false,
    val isDeepDoze: Boolean = false,
    val connectivityChangedCount: Int = 0,
    val hardwareCycleCount: Int? = null,
    val powerProfileDesignMah: Int? = null,
    val sysfsChargeFullUah: Long? = null,
    val sysfsChargeFullDesignUah: Long? = null,
    val sysfsBatteryFccMah: Int? = null,
    val sysfsBatterySohPercent: Float? = null,
    val technology: String = "Li-ion",
)

@Serializable
data class CalibratedTelemetry(
    val timestampMs: Long,
    val levelPercent: Int,
    val packVoltageMv: Int,
    val perCellVoltageMv: Int,
    val isDualCell: Boolean,
    val currentMa: Double,
    val powerWatts: Double,
    val temperatureC: Double,
    val chargeCounterMah: Double?,
    val isCharging: Boolean,
    val isFull: Boolean,
    val plugType: ChargePlugType,
    val healthStatus: BatteryHealthStatus,
    val technology: String,
)

@Serializable
data class BatteryRunStats(
    val runId: Long,
    val startWallClockMs: Long,
    val lastUpdateWallClockMs: Long,
    val startLevelPercent: Int,
    val currentLevelPercent: Int,
    val endReason: RunEndReason = RunEndReason.ACTIVE,
    val fullTargetReachedPendingUnplug: Boolean = false,

    // Time accounting (ms)
    val timeOnBatteryRealtimeMs: Long = 0L,
    val timeOnBatteryUptimeMs: Long = 0L,
    val screenOnDurationMs: Long = 0L,
    val screenOnCount: Int = 0,
    val screenOffDurationMs: Long = 0L,
    val screenOffUptimeMs: Long = 0L,
    val deepSleepDurationMs: Long = 0L,
    val totalRunTimeRealtimeMs: Long = 0L,
    val totalRunTimeUptimeMs: Long = 0L,

    // Doze accounting (ms)
    val lightDozeDurationMs: Long = 0L,
    val lightDozeCount: Int = 0,
    val longestLightDozeMs: Long = 0L,
    val deepDozeDurationMs: Long = 0L,
    val deepDozeCount: Int = 0,
    val longestDeepDozeMs: Long = 0L,
    val screenDozeDurationMs: Long = 0L,

    // Drain & Discharge (% and mAh / mWh)
    val screenOnDrainedPercent: Double = 0.0,
    val screenOffDrainedPercent: Double = 0.0,
    val lightDozeDrainedPercent: Double = 0.0,
    val deepDozeDrainedPercent: Double = 0.0,

    val totalDischargeMah: Double = 0.0,
    val screenOnDischargeMah: Double = 0.0,
    val screenOffDischargeMah: Double = 0.0,
    val screenDozeDischargeMah: Double = 0.0,
    val lightDozeDischargeMah: Double = 0.0,
    val deepDozeDischargeMah: Double = 0.0,
    val totalDischargeMwh: Double = 0.0,

    // Voltage / Temp / Current envelopes
    val minVoltageMv: Int = Int.MAX_VALUE,
    val maxVoltageMv: Int = 0,
    val voltageSumMv: Long = 0L,
    val sampleCount: Long = 0L,
    val minTempC: Double = Double.MAX_VALUE,
    val maxTempC: Double = -Double.MAX_VALUE,
    val peakChargeWatts: Double = 0.0,

    // Connectivity & Wakelocks (accumulated or synced from dumpsys)
    val connectivityChanges: Int = 0,
    val totalFullWakelockMs: Long = 0L,
    val totalPartialWakelockMs: Long = 0L,
    val wifiMulticastWakelockCount: Int = 0,
    val wifiMulticastWakelockMs: Long = 0L,

    // Charge-to-cycle tracking within this run
    val percentChargedInRun: Double = 0.0,
    val mahChargedInRun: Double = 0.0,
    val learnedCapacityMahInRun: Int? = null,
) {
    val activeDrainPercentPerHour: Double
        get() = ratePerHour(screenOnDrainedPercent, screenOnDurationMs)

    val idleDrainPercentPerHour: Double
        get() = ratePerHour(screenOffDrainedPercent, screenOffDurationMs)

    val meanDozeDischargePercentPerHour: Double
        get() {
            val totalDozeMs = lightDozeDurationMs + deepDozeDurationMs
            val totalDozePct = lightDozeDrainedPercent + deepDozeDrainedPercent
            return ratePerHour(totalDozePct, totalDozeMs)
        }

    val deepSleepPercentOfScreenOff: Double
        get() = if (screenOffDurationMs > 0L) {
            (deepSleepDurationMs.toDouble() / screenOffDurationMs.toDouble() * 100.0).coerceIn(0.0, 100.0)
        } else {
            0.0
        }

    val screenOffAwakeMs: Long
        get() = (screenOffDurationMs - deepSleepDurationMs).coerceAtLeast(0L)

    val screenOffAwakePercent: Double
        get() = if (screenOffDurationMs > 0L) {
            (screenOffAwakeMs.toDouble() / screenOffDurationMs.toDouble() * 100.0).coerceIn(0.0, 100.0)
        } else {
            0.0
        }

    val avgVoltageMv: Int
        get() = if (sampleCount > 0L) (voltageSumMv / sampleCount).toInt() else 0

    val estimatedRemainingMs: Long
        get() {
            val totalDrainPct = screenOnDrainedPercent + screenOffDrainedPercent
            if (totalDrainPct <= 0.1 || timeOnBatteryRealtimeMs <= 0L) return 0L
            val avgRatePerMs = totalDrainPct / timeOnBatteryRealtimeMs.toDouble()
            return (currentLevelPercent.toDouble() / avgRatePerMs).toLong().coerceAtLeast(0L)
        }

    private fun ratePerHour(deltaPercent: Double, durationMs: Long): Double {
        if (durationMs < 1_000L) return 0.0
        val hours = durationMs.toDouble() / 3_600_000.0
        return (deltaPercent / hours).coerceAtLeast(0.0)
    }
}

@Serializable
data class BatteryHealthSummary(
    val designCapacityMah: Int,
    val learnedCapacityMah: Int,
    val hardwareFccMah: Int? = null,
    val hardwareSohPercent: Float? = null,
    val healthPercent: Float,
    val equivalentFullCycles: Double,
    val hardwareCycleCount: Int? = null,
    val lastRunCapacityMah: Int? = null,
    val validSamplesCount: Int = 0,
)
