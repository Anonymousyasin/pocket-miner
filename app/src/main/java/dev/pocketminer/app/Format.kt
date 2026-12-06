package dev.pocketminer.app

import java.util.Locale

object Format {

    fun rate(value: Double): String = when {
        value >= 1_000_000_000 -> String.format(Locale.US, "%.2f GH/s", value / 1_000_000_000)
        value >= 1_000_000 -> String.format(Locale.US, "%.2f MH/s", value / 1_000_000)
        value >= 1_000 -> String.format(Locale.US, "%.2f kH/s", value / 1_000)
        else -> String.format(Locale.US, "%.0f H/s", value)
    }

    fun uptime(ms: Long): String {
        val total = ms / 1000
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
