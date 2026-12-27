package dev.anode.core.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CycleStepResult(
    val activeRun: BatteryRunStats,
    val archivedRun: BatteryRunStats? = null,
    val learnedObservation: CapacityObservation? = null,
)

/**
 * Pure state machine that tracks every battery interval (Screen On, Screen Off, Deep Sleep,
 * Light/Deep Doze, Drain, Discharge mAh/mWh) and handles auto-reset at 100% + crash/shutdown recovery.
 */
class BatteryCycleEngine(
    private var nextRunId: Long = 1L,
) {
    private var prevRaw: RawBatterySnapshot? = null
    private var prevCalibrated: CalibratedTelemetry? = null
    private var currentLightDozeStreakMs: Long = 0L
    private var currentDeepDozeStreakMs: Long = 0L
    private var dischargeWindowStartPct: Int? = null
    private var dischargeWindowStartCounterMah: Double? = null
    private var dischargeWindowIntegratedMah: Double = 0.0

    fun startNewRun(
        initialRaw: RawBatterySnapshot,
        config: CalibrationConfig,
    ): BatteryRunStats {
        val cal = CalibrationEngine.calibrate(initialRaw, config)
        prevRaw = initialRaw
        prevCalibrated = cal
        currentLightDozeStreakMs = 0L
        currentDeepDozeStreakMs = 0L
        resetDischargeWindow(cal)

        return BatteryRunStats(
            runId = nextRunId++,
            startWallClockMs = initialRaw.timestampMs,
            lastUpdateWallClockMs = initialRaw.timestampMs,
            startLevelPercent = cal.levelPercent,
            currentLevelPercent = cal.levelPercent,
            minVoltageMv = cal.packVoltageMv,
            maxVoltageMv = cal.packVoltageMv,
            voltageSumMv = cal.packVoltageMv.toLong(),
            sampleCount = 1L,
            minTempC = cal.temperatureC,
            maxTempC = cal.temperatureC,
        )
    }

    fun onSnapshot(
        currentRun: BatteryRunStats,
        raw: RawBatterySnapshot,
        config: CalibrationConfig,
    ): CycleStepResult {
        val cal = CalibrationEngine.calibrate(raw, config)
        val prevR = prevRaw
        val prevC = prevCalibrated

        if (prevR == null || prevC == null) {
            prevRaw = raw
            prevCalibrated = cal
            resetDischargeWindow(cal)
            return CycleStepResult(activeRun = currentRun)
        }

        // Handle reboot where elapsedRealtime / uptime reset to < prev
        val isRebootDelta = raw.elapsedRealtimeMs < prevR.elapsedRealtimeMs || raw.uptimeMs < prevR.uptimeMs
        val deltaRealtimeMs = if (isRebootDelta) {
            (raw.timestampMs - prevR.timestampMs).coerceIn(0L, 3_600_000L * 24)
        } else {
            (raw.elapsedRealtimeMs - prevR.elapsedRealtimeMs).coerceAtLeast(0L)
        }
        val deltaUptimeMs = if (isRebootDelta) {
            deltaRealtimeMs / 3L
        } else {
            (raw.uptimeMs - prevR.uptimeMs).coerceIn(0L, deltaRealtimeMs)
        }
        val deltaDeepSleepMs = (deltaRealtimeMs - deltaUptimeMs).coerceAtLeast(0L)

        var updated = currentRun.copy(
            lastUpdateWallClockMs = raw.timestampMs,
            currentLevelPercent = cal.levelPercent,
            totalRunTimeRealtimeMs = currentRun.totalRunTimeRealtimeMs + deltaRealtimeMs,
            totalRunTimeUptimeMs = currentRun.totalRunTimeUptimeMs + deltaUptimeMs,
            minVoltageMv = min(currentRun.minVoltageMv, cal.packVoltageMv),
            maxVoltageMv = max(currentRun.maxVoltageMv, cal.packVoltageMv),
            voltageSumMv = currentRun.voltageSumMv + cal.packVoltageMv.toLong(),
            sampleCount = currentRun.sampleCount + 1L,
            minTempC = min(currentRun.minTempC, cal.temperatureC),
            maxTempC = max(currentRun.maxTempC, cal.temperatureC),
            peakChargeWatts = if (cal.isCharging) max(currentRun.peakChargeWatts, cal.powerWatts) else currentRun.peakChargeWatts,
            connectivityChanges = max(currentRun.connectivityChanges, raw.connectivityChangedCount),
        )

        val deltaLevel = cal.levelPercent - prevC.levelPercent
        val avgCurrentMa = (abs(prevC.currentMa) + abs(cal.currentMa)) / 2.0
        val avgVoltageV = ((prevC.packVoltageMv + cal.packVoltageMv) / 2.0) / 1000.0
        val deltaHours = deltaRealtimeMs.toDouble() / 3_600_000.0
        val integratedMah = avgCurrentMa * deltaHours
        val integratedMwh = integratedMah * avgVoltageV

        var observation: CapacityObservation? = null

        if (!cal.isCharging && !prevC.isCharging) {
            // Discharging interval
            val drainedPct = if (deltaLevel < 0) abs(deltaLevel).toDouble() else 0.0
            val deltaCounterMah = if (prevC.chargeCounterMah != null && cal.chargeCounterMah != null) {
                (prevC.chargeCounterMah - cal.chargeCounterMah).coerceAtLeast(0.0)
            } else {
                integratedMah
            }
            val dischargedMah = if (deltaCounterMah > 0.0) deltaCounterMah else integratedMah

            dischargeWindowIntegratedMah += dischargedMah

            updated = updated.copy(
                timeOnBatteryRealtimeMs = updated.timeOnBatteryRealtimeMs + deltaRealtimeMs,
                timeOnBatteryUptimeMs = updated.timeOnBatteryUptimeMs + deltaUptimeMs,
                totalDischargeMah = updated.totalDischargeMah + dischargedMah,
                totalDischargeMwh = updated.totalDischargeMwh + integratedMwh,
            )

            if (prevR.isScreenOn) {
                val screenTurnedOnNow = if (!prevR.isScreenOn && raw.isScreenOn) 1 else 0
                updated = updated.copy(
                    screenOnDurationMs = updated.screenOnDurationMs + deltaRealtimeMs,
                    screenOnDrainedPercent = updated.screenOnDrainedPercent + drainedPct,
                    screenOnDischargeMah = updated.screenOnDischargeMah + dischargedMah,
                    screenOnCount = updated.screenOnCount + screenTurnedOnNow,
                )
            } else {
                val screenTurnedOnNow = if (raw.isScreenOn) 1 else 0
                updated = updated.copy(
                    screenOffDurationMs = updated.screenOffDurationMs + deltaRealtimeMs,
                    screenOffUptimeMs = updated.screenOffUptimeMs + deltaUptimeMs,
                    deepSleepDurationMs = updated.deepSleepDurationMs + deltaDeepSleepMs,
                    screenOffDrainedPercent = updated.screenOffDrainedPercent + drainedPct,
                    screenOffDischargeMah = updated.screenOffDischargeMah + dischargedMah,
                    screenOnCount = updated.screenOnCount + screenTurnedOnNow,
                )

                if (prevR.isDeepDoze) {
                    currentDeepDozeStreakMs += deltaRealtimeMs
                    val entered = if (!prevR.isDeepDoze) 1 else 0
                    updated = updated.copy(
                        deepDozeDurationMs = updated.deepDozeDurationMs + deltaRealtimeMs,
                        deepDozeCount = updated.deepDozeCount + entered,
                        longestDeepDozeMs = max(updated.longestDeepDozeMs, currentDeepDozeStreakMs),
                        deepDozeDrainedPercent = updated.deepDozeDrainedPercent + drainedPct,
                        deepDozeDischargeMah = updated.deepDozeDischargeMah + dischargedMah,
                        screenDozeDurationMs = updated.screenDozeDurationMs + deltaRealtimeMs,
                        screenDozeDischargeMah = updated.screenDozeDischargeMah + dischargedMah,
                    )
                } else {
                    currentDeepDozeStreakMs = 0L
                }

                if (prevR.isLightDoze && !prevR.isDeepDoze) {
                    currentLightDozeStreakMs += deltaRealtimeMs
                    val entered = if (!prevR.isLightDoze) 1 else 0
                    updated = updated.copy(
                        lightDozeDurationMs = updated.lightDozeDurationMs + deltaRealtimeMs,
                        lightDozeCount = updated.lightDozeCount + entered,
                        longestLightDozeMs = max(updated.longestLightDozeMs, currentLightDozeStreakMs),
                        lightDozeDrainedPercent = updated.lightDozeDrainedPercent + drainedPct,
                        lightDozeDischargeMah = updated.lightDozeDischargeMah + dischargedMah,
                        screenDozeDurationMs = updated.screenDozeDurationMs + deltaRealtimeMs,
                        screenDozeDischargeMah = updated.screenDozeDischargeMah + dischargedMah,
                    )
                } else {
                    currentLightDozeStreakMs = 0L
                }
            }

            // Check if discharge window reached threshold to learn capacity
            val startPct = dischargeWindowStartPct
            if (startPct != null && (startPct - cal.levelPercent) >= config.minDeltaSocForCapacityLearning) {
                observation = CapacityHealthCalculator.estimateFromWindow(
                    startLevelPercent = startPct,
                    endLevelPercent = cal.levelPercent,
                    startChargeCounterMah = dischargeWindowStartCounterMah,
                    endChargeCounterMah = cal.chargeCounterMah,
                    integratedMahFallback = dischargeWindowIntegratedMah,
                    minDeltaSoc = config.minDeltaSocForCapacityLearning,
                )
                if (observation != null) {
                    updated = updated.copy(learnedCapacityMahInRun = observation.estimatedFullMah)
                }
            }
        } else if (cal.isCharging) {
            // Charging interval (partial charges accumulate cycle %, without resetting run)
            val gainedPct = if (deltaLevel > 0) deltaLevel.toDouble() else 0.0
            updated = updated.copy(
                percentChargedInRun = updated.percentChargedInRun + gainedPct,
                mahChargedInRun = updated.mahChargedInRun + integratedMah,
            )
            resetDischargeWindow(cal)
        }

        // Handle 100% (or custom target) auto-reset state machine
        val reachedTarget = cal.levelPercent >= config.resetTargetPercent || cal.isFull
        var archived: BatteryRunStats? = null

        if (cal.isCharging && reachedTarget) {
            when (config.resetTriggerMode) {
                ResetTriggerMode.IMMEDIATE_AT_TARGET -> {
                    archived = updated.copy(endReason = RunEndReason.CHARGED_TO_TARGET_IMMEDIATE)
                    updated = startNewRun(raw, config)
                }
                ResetTriggerMode.ON_UNPLUG_AT_TARGET -> {
                    updated = updated.copy(fullTargetReachedPendingUnplug = true)
                }
            }
        } else if (!cal.isCharging && updated.fullTargetReachedPendingUnplug) {
            archived = updated.copy(
                endReason = RunEndReason.CHARGED_TO_TARGET_UNPLUGGED,
                fullTargetReachedPendingUnplug = false,
            )
            updated = startNewRun(raw, config)
        }

        prevRaw = raw
        prevCalibrated = cal

        return CycleStepResult(
            activeRun = updated,
            archivedRun = archived,
            learnedObservation = observation,
        )
    }

    fun onShutdownOrBatteryDead(
        currentRun: BatteryRunStats,
        isBatteryDead: Boolean,
    ): BatteryRunStats {
        return currentRun.copy(
            endReason = if (isBatteryDead) RunEndReason.BATTERY_DEAD else currentRun.endReason,
        )
    }

    fun manualReset(
        currentRun: BatteryRunStats,
        raw: RawBatterySnapshot,
        config: CalibrationConfig,
    ): CycleStepResult {
        val archived = currentRun.copy(endReason = RunEndReason.MANUAL_RESET)
        val fresh = startNewRun(raw, config)
        return CycleStepResult(activeRun = fresh, archivedRun = archived)
    }

    private fun resetDischargeWindow(cal: CalibratedTelemetry) {
        dischargeWindowStartPct = cal.levelPercent
        dischargeWindowStartCounterMah = cal.chargeCounterMah
        dischargeWindowIntegratedMah = 0.0
    }
}
