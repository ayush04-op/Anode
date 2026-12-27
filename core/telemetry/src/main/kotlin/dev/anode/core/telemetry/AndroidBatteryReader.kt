package dev.anode.core.telemetry

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.topjohnwu.superuser.Shell
import dev.anode.core.engine.BatteryHealthStatus
import dev.anode.core.engine.ChargePlugType
import dev.anode.core.engine.RawBatterySnapshot
import java.io.File

class AndroidBatteryReader(private val context: Context) {

    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val cachedPowerProfileDesignMah: Int? by lazy { readPowerProfileDesignCapacity() }

    fun captureSnapshot(connectivityChanges: Int = 0): RawBatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            ?.takeIf { it >= 0 }
            ?: batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tempDeciC = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250) ?: 250
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"

        val cycleCount = if (Build.VERSION.SDK_INT >= 34) {
            intent?.getIntExtra("android.os.extra.CYCLE_COUNT", -1)?.takeIf { it >= 0 }
        } else {
            null
        }

        val currentNow = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val chargeCounter = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            .takeIf { it > 0L && it != Long.MIN_VALUE }

        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL

        val plugType = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> ChargePlugType.AC
            BatteryManager.BATTERY_PLUGGED_USB -> ChargePlugType.USB
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> ChargePlugType.WIRELESS
            BatteryManager.BATTERY_PLUGGED_DOCK -> ChargePlugType.DOCK
            else -> ChargePlugType.NONE
        }

        val healthStatus = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> BatteryHealthStatus.GOOD
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> BatteryHealthStatus.OVERHEAT
            BatteryManager.BATTERY_HEALTH_DEAD -> BatteryHealthStatus.DEAD
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> BatteryHealthStatus.OVER_VOLTAGE
            BatteryManager.BATTERY_HEALTH_COLD -> BatteryHealthStatus.COLD
            else -> BatteryHealthStatus.UNKNOWN
        }

        val isDeepDoze = powerManager.isDeviceIdleMode
        val isLightDoze = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            powerManager.isDeviceLightIdleMode
        } else {
            false
        }

        val sysfs = readOptionalSysfs()

        return RawBatterySnapshot(
            timestampMs = System.currentTimeMillis(),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            uptimeMs = SystemClock.uptimeMillis(),
            levelPercent = level,
            scale = scale,
            voltageMv = voltageMv,
            rawCurrentMicroOrMilli = currentNow,
            chargeCounterUah = chargeCounter,
            temperatureDeciC = tempDeciC,
            isCharging = isCharging,
            isFull = isFull,
            plugType = plugType,
            healthStatus = healthStatus,
            isScreenOn = powerManager.isInteractive,
            isLightDoze = isLightDoze,
            isDeepDoze = isDeepDoze,
            connectivityChangedCount = connectivityChanges,
            hardwareCycleCount = cycleCount ?: sysfs.cycleCount,
            powerProfileDesignMah = cachedPowerProfileDesignMah,
            sysfsChargeFullUah = sysfs.chargeFullUah,
            sysfsChargeFullDesignUah = sysfs.chargeFullDesignUah,
            sysfsBatteryFccMah = sysfs.oplusFccMah,
            sysfsBatterySohPercent = sysfs.oplusSohPercent,
            technology = tech,
        )
    }

    @SuppressLint("PrivateApi")
    private fun readPowerProfileDesignCapacity(): Int? {
        return runCatching {
            val clazz = Class.forName("com.android.internal.os.PowerProfile")
            val instance = clazz.getConstructor(Context::class.java).newInstance(context)
            val method = clazz.getMethod("getBatteryCapacity")
            (method.invoke(instance) as? Double)?.toInt()?.takeIf { it in 500..20000 }
        }.getOrNull()
    }

    private data class OptionalSysfsData(
        val cycleCount: Int? = null,
        val chargeFullUah: Long? = null,
        val chargeFullDesignUah: Long? = null,
        val oplusFccMah: Int? = null,
        val oplusSohPercent: Float? = null,
    )

    private fun readOptionalSysfs(): OptionalSysfsData {
        // Universal read-only sysfs discovery (works if SELinux allows or if root is granted)
        val batteryDir = File("/sys/class/power_supply/battery")
        val cycle = readSysfsLong(File(batteryDir, "cycle_count"))?.toInt()
        val chargeFull = readSysfsLong(File(batteryDir, "charge_full"))
        val chargeFullDesign = readSysfsLong(File(batteryDir, "charge_full_design"))

        // Optional OPlus/OnePlus/Realme fuel-gauge nodes when root is granted
        val oplusDir = File("/sys/class/oplus_chg/battery")
        val oplusFcc = readSysfsLong(File(oplusDir, "battery_fcc"))?.toInt()
        val oplusSoh = readSysfsLong(File(oplusDir, "battery_soh"))?.toFloat()

        return OptionalSysfsData(
            cycleCount = cycle,
            chargeFullUah = chargeFull,
            chargeFullDesignUah = chargeFullDesign,
            oplusFccMah = oplusFcc,
            oplusSohPercent = oplusSoh,
        )
    }

    private fun readSysfsLong(file: File): Long? {
        runCatching {
            if (file.canRead()) {
                return file.readText().trim().toLongOrNull()
            }
        }
        if (Shell.isAppGrantedRoot() == true) {
            val out = Shell.cmd("cat ${file.absolutePath} 2>/dev/null").exec()
            if (out.isSuccess) {
                return out.out.firstOrNull()?.trim()?.toLongOrNull()
            }
        }
        return null
    }
}
