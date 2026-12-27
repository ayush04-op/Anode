package dev.anode.core.telemetry

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppBatteryEntry(
    val packageName: String,
    val appName: String,
    val foregroundTimeMs: Long,
    val estimatedMah: Double,
    val estimatedPercent: Double,
    val source: String,
)

data class ComponentPowerEntry(
    val name: String,
    val powerMah: Double,
    val percentOfTotal: Double,
)

class AppBatteryStatsReader(private val context: Context) {

    suspend fun loadAppStats(
        sinceEpochMs: Long,
        totalRunDischargeMah: Double,
    ): List<AppBatteryEntry> = withContext(Dispatchers.IO) {
        val dumpsysEntries = tryReadDumpsysAppStats()
        if (dumpsysEntries.isNotEmpty()) return@withContext dumpsysEntries

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@withContext emptyList()
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, sinceEpochMs, now)
            .orEmpty()
            .filter { it.totalTimeInForeground > 1_000L }

        val totalFgMs = stats.sumOf { it.totalTimeInForeground }.coerceAtLeast(1L)
        val pm = context.packageManager

        stats
            .groupBy { it.packageName }
            .map { (pkg, items) ->
                val fgMs = items.sumOf { it.totalTimeInForeground }
                val share = fgMs.toDouble() / totalFgMs.toDouble()
                val label = resolveAppLabel(pm, pkg)
                AppBatteryEntry(
                    packageName = pkg,
                    appName = label,
                    foregroundTimeMs = fgMs,
                    estimatedMah = totalRunDischargeMah * share,
                    estimatedPercent = share * 100.0,
                    source = "UsageStats",
                )
            }
            .sortedByDescending { it.foregroundTimeMs }
            .take(40)
    }

    suspend fun loadComponentPowerUse(): List<ComponentPowerEntry> = withContext(Dispatchers.IO) {
        if (Shell.isAppGrantedRoot() != true && !hasDumpPermission()) {
            return@withContext emptyList()
        }
        val lines = executeDump("dumpsys batterystats --charged") ?: return@withContext emptyList()
        val result = mutableListOf<ComponentPowerEntry>()
        var inEstimatedPower = false
        val regex = Regex("""^\s*(Screen|CPU|Wifi|Mobile|Bluetooth|Camera|Audio|Video|Sensors|Idle|Phone|Flashlight)\s*:\s*([0-9.]+)\s*mAh""", RegexOption.IGNORE_CASE)

        for (line in lines) {
            if (line.contains("Estimated power use", ignoreCase = true)) {
                inEstimatedPower = true
                continue
            }
            if (inEstimatedPower) {
                if (line.isBlank()) break
                val m = regex.find(line)
                if (m != null) {
                    val name = m.groupValues[1]
                    val mah = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    result.add(ComponentPowerEntry(name = name, powerMah = mah, percentOfTotal = 0.0))
                }
            }
        }
        val sum = result.sumOf { it.powerMah }.coerceAtLeast(0.01)
        result.map { it.copy(percentOfTotal = (it.powerMah / sum) * 100.0) }
            .sortedByDescending { it.powerMah }
    }

    private fun tryReadDumpsysAppStats(): List<AppBatteryEntry> {
        if (Shell.isAppGrantedRoot() != true && !hasDumpPermission()) return emptyList()
        val lines = executeDump("dumpsys batterystats --charged") ?: return emptyList()
        val pm = context.packageManager
        val regex = Regex("""^\s*Uid\s+([a-zA-Z0-9_]+):\s+([0-9.]+)""")
        val entries = mutableListOf<AppBatteryEntry>()

        for (line in lines) {
            val match = regex.find(line) ?: continue
            val uidToken = match.groupValues[1]
            val mah = match.groupValues[2].toDoubleOrNull() ?: continue
            if (mah <= 0.1) continue
            entries.add(
                AppBatteryEntry(
                    packageName = uidToken,
                    appName = resolveAppLabel(pm, uidToken),
                    foregroundTimeMs = 0L,
                    estimatedMah = mah,
                    estimatedPercent = 0.0,
                    source = "batterystats",
                ),
            )
        }
        val total = entries.sumOf { it.estimatedMah }.coerceAtLeast(0.01)
        return entries
            .map { it.copy(estimatedPercent = (it.estimatedMah / total) * 100.0) }
            .sortedByDescending { it.estimatedMah }
            .take(40)
    }

    private fun hasDumpPermission(): Boolean {
        return context.checkSelfPermission("android.permission.DUMP") == PackageManager.PERMISSION_GRANTED
    }

    private fun executeDump(cmd: String): List<String>? {
        if (Shell.isAppGrantedRoot() == true) {
            val res = Shell.cmd(cmd).exec()
            if (res.isSuccess) return res.out
        }
        return null
    }

    private fun resolveAppLabel(pm: PackageManager, pkg: String): String {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
    }
}
