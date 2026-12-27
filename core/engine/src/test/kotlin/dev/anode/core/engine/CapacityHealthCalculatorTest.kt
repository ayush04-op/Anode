package dev.anode.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CapacityHealthCalculatorTest {

    @Test
    fun `computes median learned capacity and health percent from observations`() {
        val observations = listOf(
            CapacityObservation(deltaPercent = 50, deltaMah = 2250.0), // 4500
            CapacityObservation(deltaPercent = 40, deltaMah = 1840.0), // 4600
            CapacityObservation(deltaPercent = 30, deltaMah = 1365.0), // 4550
        )

        val summary = CapacityHealthCalculator.computeHealthSummary(
            designCapacityMah = 5000,
            observations = observations,
            totalEquivalentFullCycles = 12.4,
            hardwareCycleCount = 14,
        )

        assertThat(summary.learnedCapacityMah).isEqualTo(4550)
        assertThat(summary.healthPercent).isWithin(0.01f).of(91.0f)
        assertThat(summary.equivalentFullCycles).isWithin(0.01).of(12.4)
        assertThat(summary.hardwareCycleCount).isEqualTo(14)
    }

    @Test
    fun `rejects small delta SOC windows below threshold`() {
        val obs = CapacityHealthCalculator.estimateFromWindow(
            startLevelPercent = 80,
            endLevelPercent = 70,
            startChargeCounterMah = 4000.0,
            endChargeCounterMah = 3500.0,
            integratedMahFallback = 500.0,
            minDeltaSoc = 25,
        )

        assertThat(obs).isNull()
    }
}
