package dev.anode.core.design

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun duration(ms: Long): String {
        if (ms <= 0L) return "0s"
        val totalSeconds = ms / 1000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return buildString {
            if (days > 0) append("${days}d ")
            if (hours > 0 || days > 0) append("${hours}h ")
            if (minutes > 0 || hours > 0 || days > 0) append("${minutes}m ")
            append("${seconds}s")
        }.trim()
    }

    fun clockTime(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US)
        return sdf.format(Date(epochMs))
    }

    fun percent(value: Double, decimals: Int = 2): String =
        String.format(Locale.US, "%.${decimals}f%%", value)

    fun temp(celsius: Double, useFahrenheit: Boolean): String = if (useFahrenheit) {
        String.format(Locale.US, "%.1f°F", celsius * 9.0 / 5.0 + 32.0)
    } else {
        String.format(Locale.US, "%.1f°C", celsius)
    }
}
