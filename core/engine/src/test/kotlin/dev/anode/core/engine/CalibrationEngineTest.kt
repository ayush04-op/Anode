package dev.anode.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CalibrationEngineTest {

    @Test
    fun `detects dual cell 2S1P from pack voltage and normalizes wattage`() {
        val raw = RawBatterySnapshot(
            timestampMs = 1_000L,
            elapsedRealtimeMs = 1_000L,
            uptimeMs = 1_000L,
            levelPercent = 80,
            voltageMv = 8_400,
            rawCurrentMicroOrMilli = -1_500_000L, // 1.5A in uA
            chargeCounterUah = 2_000_000L, // single cell 2000mAh reported
            temperatureDeciC = 325,
            isCharging = false,
            isFull = false,
            plugType = ChargePlugType.NONE,
            isScreenOn = true,
            powerProfileDesignMah = 5_000,
        )

        val cal = CalibrationEngine.calibrate(raw, CalibrationConfig())

        assertThat(cal.isDualCell).isTrue()
        assertThat(cal.packVoltageMv).isEqualTo(8_400)
        assertThat(cal.perCellVoltageMv).isEqualTo(4_200)
        assertThat(cal.currentMa).isWithin(0.01).of(-1500.0)
        assertThat(cal.powerWatts).isWithin(0.01).of(-12.6)
        assertThat(cal.chargeCounterMah).isWithin(0.01).of(4000.0)
        assertThat(cal.temperatureC).isWithin(0.01).of(32.5)
    }

    @Test
    fun `handles single cell phone reporting mA instead of uA`() {
        val raw = RawBatterySnapshot(
            timestampMs = 1_000L,
            elapsedRealtimeMs = 1_000L,
            uptimeMs = 1_000L,
            levelPercent = 50,
            voltageMv = 3_900,
            rawCurrentMicroOrMilli = 2_000L, // 2000 mA
            chargeCounterUah = 2_400_000L,
            temperatureDeciC = 290,
            isCharging = true,
            isFull = false,
            plugType = ChargePlugType.AC,
            isScreenOn = false,
            powerProfileDesignMah = 4_800,
        )

        val cal = CalibrationEngine.calibrate(raw, CalibrationConfig())

        assertThat(cal.isDualCell).isFalse()
        assertThat(cal.currentMa).isWithin(0.01).of(2000.0)
        assertThat(cal.powerWatts).isWithin(0.01).of(7.8)
        assertThat(cal.chargeCounterMah).isWithin(0.01).of(2400.0)
    }
}
