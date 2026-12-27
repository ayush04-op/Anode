package dev.anode.core.engine

import kotlin.math.abs
import kotlin.math.roundToInt

data class CapacityObservation(
    val deltaPercent: Int,
    val deltaMah: Double,
) {
    val estimatedFullMah: Int
        get() = if (deltaPercent > 0) ((deltaMah / deltaPercent.toDouble()) * 100.0).roundToInt() else 0
}

/**
 * Computes actual/learned battery capacity and health % entirely in-app
 * using coulomb-counter deltas and a rolling median outlier filter.
 */
object CapacityHealthCalculator {

    fun estimateFromWindow(
        startLevelPercent: Int,
        endLevelPercent: Int,
        startChargeCounterMah: Double?,
        endChargeCounterMah: Double?,
        integratedMahFallback: Double,
        minDeltaSoc: Int = 25,
    ): CapacityObservation? {
        val deltaPct = abs(endLevelPercent - startLevelPercent)
        if (deltaPct < minDeltaSoc) return null

        val deltaMah = if (startChargeCounterMah != null && endChargeCounterMah != null) {
            abs(endChargeCounterMah - startChargeCounterMah)
        } else {
            abs(integratedMahFallback)
        }

        if (deltaMah <= 50.0) return null

        val obs = CapacityObservation(deltaPercent = deltaPct, deltaMah = deltaMah)
        return if (obs.estimatedFullMah in 800..15000) obs else null
    }

    fun computeHealthSummary(
        designCapacityMah: Int,
        observations: List<CapacityObservation>,
        totalEquivalentFullCycles: Double,
        hardwareCycleCount: Int? = null,
        hardwareFccMah: Int? = null,
        hardwareSohPercent: Float? = null,
        lastRunCapacityMah: Int? = null,
    ): BatteryHealthSummary {
        val learnedMah = if (observations.isNotEmpty()) {
            val sorted = observations.map { it.estimatedFullMah }.sorted()
            val mid = sorted.size / 2
            if (sorted.size % 2 == 1) sorted[mid] else ((sorted[mid - 1] + sorted[mid]) / 2.0).roundToInt()
        } else {
            hardwareFccMah ?: lastRunCapacityMah ?: designCapacityMah
        }

        val healthPct = if (designCapacityMah > 0) {
            ((learnedMah.toFloat() / designCapacityMah.toFloat()) * 100f).coerceIn(1f, 115f)
        } else {
            100f
        }

        return BatteryHealthSummary(
            designCapacityMah = designCapacityMah,
            learnedCapacityMah = learnedMah,
            hardwareFccMah = hardwareFccMah,
            hardwareSohPercent = hardwareSohPercent,
            healthPercent = healthPct,
            equivalentFullCycles = totalEquivalentFullCycles,
            hardwareCycleCount = hardwareCycleCount,
            lastRunCapacityMah = lastRunCapacityMah,
            validSamplesCount = observations.size,
        )
    }
}
