package dev.anode.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BatteryCycleEngineTest {

    private fun snap(
        tMs: Long,
        realtimeMs: Long = tMs,
        uptimeMs: Long = tMs,
        level: Int,
        charging: Boolean = false,
        screenOn: Boolean = true,
        lightDoze: Boolean = false,
        deepDoze: Boolean = false,
        counterUah: Long = level * 50_000L,
    ) = RawBatterySnapshot(
        timestampMs = tMs,
        elapsedRealtimeMs = realtimeMs,
        uptimeMs = uptimeMs,
        levelPercent = level,
        voltageMv = 4_000,
        rawCurrentMicroOrMilli = if (charging) 2_000_000L else -500_000L,
        chargeCounterUah = counterUah,
        temperatureDeciC = 300,
        isCharging = charging,
        isFull = charging && level >= 100,
        plugType = if (charging) ChargePlugType.AC else ChargePlugType.NONE,
        isScreenOn = screenOn,
        isLightDoze = lightDoze,
        isDeepDoze = deepDoze,
        powerProfileDesignMah = 5_000,
    )

    @Test
    fun `tracks screen on active drain, screen off deep sleep, and doze discharge`() {
        val engine = BatteryCycleEngine()
        val config = CalibrationConfig()

        var run = engine.startNewRun(snap(tMs = 0L, level = 100, screenOn = true), config)

        // 1 hour screen on, 10% drain
        run = engine.onSnapshot(
            run,
            snap(tMs = 3_600_000L, realtimeMs = 3_600_000L, uptimeMs = 3_600_000L, level = 90, screenOn = true),
            config,
        ).activeRun

        assertThat(run.screenOnDurationMs).isEqualTo(3_600_000L)
        assertThat(run.activeDrainPercentPerHour).isWithin(0.01).of(10.0)

        // Screen turns off at 1h (ACTION_SCREEN_OFF broadcast)
        run = engine.onSnapshot(
            run,
            snap(tMs = 3_600_000L, realtimeMs = 3_600_000L, uptimeMs = 3_600_000L, level = 90, screenOn = false, deepDoze = true),
            config,
        ).activeRun

        // 1 hour screen off in deep doze (50 min deep sleep, 10 min awake), 1% drain
        run = engine.onSnapshot(
            run,
            snap(
                tMs = 7_200_000L,
                realtimeMs = 7_200_000L,
                uptimeMs = 4_200_000L, // +600s awake, +3000s deep sleep
                level = 89,
                screenOn = false,
                deepDoze = true,
            ),
            config,
        ).activeRun

        assertThat(run.screenOffDurationMs).isEqualTo(3_600_000L)
        assertThat(run.deepSleepDurationMs).isEqualTo(3_000_000L)
        assertThat(run.idleDrainPercentPerHour).isWithin(0.01).of(1.0)
    }

    @Test
    fun `partial charge does not reset run, while unplugging at 100 archives last run and resets`() {
        val engine = BatteryCycleEngine()
        val config = CalibrationConfig(
            resetTargetPercent = 100,
            resetTriggerMode = ResetTriggerMode.ON_UNPLUG_AT_TARGET,
        )

        var run = engine.startNewRun(snap(tMs = 0L, level = 80, screenOn = true), config)

        // Discharge to 50%
        run = engine.onSnapshot(run, snap(tMs = 3_600_000L, level = 50, screenOn = true), config).activeRun

        // Partial charge to 75% (must NOT reset)
        val partial = engine.onSnapshot(run, snap(tMs = 4_500_000L, level = 75, charging = true, screenOn = false), config)
        assertThat(partial.archivedRun).isNull()
        assertThat(partial.activeRun.runId).isEqualTo(1L)
        assertThat(partial.activeRun.percentChargedInRun).isWithin(0.01).of(25.0)

        // Charge to 100% while still plugged in -> pending unplug
        val at100 = engine.onSnapshot(partial.activeRun, snap(tMs = 5_400_000L, level = 100, charging = true, screenOn = false), config)
        assertThat(at100.archivedRun).isNull()
        assertThat(at100.activeRun.fullTargetReachedPendingUnplug).isTrue()

        // Unplug at 100% -> archives run 1 and starts run 2
        val unplugged = engine.onSnapshot(at100.activeRun, snap(tMs = 5_500_000L, level = 100, charging = false, screenOn = true), config)
        assertThat(unplugged.archivedRun).isNotNull()
        assertThat(unplugged.archivedRun?.endReason).isEqualTo(RunEndReason.CHARGED_TO_TARGET_UNPLUGGED)
        assertThat(unplugged.activeRun.runId).isEqualTo(2L)
        assertThat(unplugged.activeRun.startLevelPercent).isEqualTo(100)
        assertThat(unplugged.activeRun.totalDischargeMah).isWithin(0.01).of(0.0)
    }
}
