package dev.anode.core.engine

import kotlin.math.abs

/**
 * Universal calibration layer that normalizes unit scales (uA vs mA, uV vs mV),
 * current polarity (sign), and 2S1P dual-cell vs 1S single-cell topologies across all OEMs.
 */
object CalibrationEngine {

    fun calibrate(
        raw: RawBatterySnapshot,
        config: CalibrationConfig,
    ): CalibratedTelemetry {
        val levelPct = ((raw.levelPercent.toDouble() / raw.scale.coerceAtLeast(1)) * 100.0)
            .toInt()
            .coerceIn(0, 100)

        val isDualCell = when (config.cellTopologyMode) {
            CellTopologyMode.DUAL_CELL_2S -> true
            CellTopologyMode.SINGLE_CELL_1S -> false
            CellTopologyMode.AUTO -> detectDualCell(raw)
        }

        val normalizedVoltageMv = normalizeVoltageMv(raw.voltageMv)
        val (packVoltageMv, perCellVoltageMv) = if (isDualCell) {
            if (normalizedVoltageMv > 5_500) {
                normalizedVoltageMv to (normalizedVoltageMv / 2)
            } else {
                (normalizedVoltageMv * 2) to normalizedVoltageMv
            }
        } else {
            normalizedVoltageMv to normalizedVoltageMv
        }

        val magnitudeMa = normalizeCurrentMa(
            rawValue = raw.rawCurrentMicroOrMilli,
            mode = config.unitScaleMode,
        )

        val signedCurrentMa = applyPolarity(
            magnitudeMa = magnitudeMa,
            rawValue = raw.rawCurrentMicroOrMilli,
            isCharging = raw.isCharging,
            polarityMode = config.polarityMode,
        )

        // Power in Watts = Pack Voltage (V) * Current (A)
        // For dual-cell 2S batteries where current is measured at pack level, packVoltage * current gives true Watts.
        val powerWatts = (packVoltageMv / 1000.0) * (signedCurrentMa / 1000.0)

        val chargeCounterMah = raw.chargeCounterUah?.let { rawCounter ->
            val rawMah = rawCounter / 1000.0
            val designMah = resolveDesignCapacityMah(raw, config)
            // Some dual-cell OEM kernels report single-cell charge_counter (~half of design mAh)
            if (isDualCell && designMah > 0 && rawMah in (designMah * 0.20)..(designMah * 0.60)) {
                rawMah * 2.0
            } else {
                rawMah
            }
        }

        return CalibratedTelemetry(
            timestampMs = raw.timestampMs,
            levelPercent = levelPct,
            packVoltageMv = packVoltageMv,
            perCellVoltageMv = perCellVoltageMv,
            isDualCell = isDualCell,
            currentMa = signedCurrentMa,
            powerWatts = powerWatts,
            temperatureC = raw.temperatureDeciC / 10.0,
            chargeCounterMah = chargeCounterMah,
            isCharging = raw.isCharging,
            isFull = raw.isFull,
            plugType = raw.plugType,
            healthStatus = raw.healthStatus,
            technology = raw.technology,
        )
    }

    fun resolveDesignCapacityMah(
        raw: RawBatterySnapshot,
        config: CalibrationConfig,
    ): Int {
        config.designCapacityMahOverride?.let { if (it > 0) return it }
        raw.sysfsChargeFullDesignUah?.let { uah ->
            val mah = (uah / 1000L).toInt()
            if (mah in 1000..15000) return mah
        }
        raw.powerProfileDesignMah?.let { mah ->
            if (mah in 1000..15000) return mah
        }
        return 4500 // Universal safe fallback when ROM omits PowerProfile
    }

    private fun detectDualCell(raw: RawBatterySnapshot): Boolean {
        val v = normalizeVoltageMv(raw.voltageMv)
        if (v > 5_500) return true
        val design = raw.powerProfileDesignMah ?: return false
        val ccUah = raw.chargeCounterUah ?: return false
        val ccMah = ccUah / 1000.0
        val pct = raw.levelPercent.coerceAtLeast(1) / 100.0
        val impliedFullMah = ccMah / pct
        return design >= 3500 && impliedFullMah in (design * 0.38)..(design * 0.62)
    }

    private fun normalizeVoltageMv(rawVoltage: Int): Int {
        return when {
            rawVoltage > 100_000 -> rawVoltage / 1000 // uV -> mV
            rawVoltage in 1..20 -> rawVoltage * 1000 // V -> mV
            else -> rawVoltage
        }
    }

    private fun normalizeCurrentMa(rawValue: Long, mode: UnitScaleMode): Double {
        val absVal = abs(rawValue).toDouble()
        return when (mode) {
            UnitScaleMode.MICRO -> absVal / 1000.0
            UnitScaleMode.MILLI -> absVal
            UnitScaleMode.AUTO -> {
                // Most Android devices report uA (e.g., 450_000 uA = 450 mA),
                // while some MediaTek/legacy kernels report mA (e.g., 450 mA).
                if (absVal >= 25_000.0) absVal / 1000.0 else absVal
            }
        }
    }

    private fun applyPolarity(
        magnitudeMa: Double,
        rawValue: Long,
        isCharging: Boolean,
        polarityMode: PolarityMode,
    ): Double {
        return when (polarityMode) {
            PolarityMode.AUTO -> if (isCharging) magnitudeMa else -magnitudeMa
            PolarityMode.NORMAL -> if (rawValue >= 0) magnitudeMa else -magnitudeMa
            PolarityMode.INVERTED -> if (rawValue >= 0) -magnitudeMa else magnitudeMa
        }
    }
}
