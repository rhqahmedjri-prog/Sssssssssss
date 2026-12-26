package com.ahmed.majra.util

import java.util.Locale

object Fmt {
    fun bytes(b: Long): String {
        if (b <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = b.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return if (i == 0) "${b} B" else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    fun speed(bps: Long): String = if (bps <= 0) "" else bytes(bps) + "/s"

    fun duration(sec: Long): String {
        if (sec <= 0) return ""
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun eta(sec: Long): String = if (sec < 0) "" else duration(maxOf(sec, 1L))
}
