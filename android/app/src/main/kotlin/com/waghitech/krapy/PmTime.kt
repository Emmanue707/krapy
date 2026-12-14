package com.waghitech.krapy

import java.util.Locale
import java.util.concurrent.TimeUnit

object PmTime {
    private const val PM_OFFSET_SEC = 10 * 3600L

    fun formatEpochMs(epochMs: Long): String {
        val secs = TimeUnit.MILLISECONDS.toSeconds(epochMs).coerceAtLeast(0)
        return formatEpochSec(secs)
    }

    fun formatEpochSec(utcSecs: Long): String {
        val local = utcSecs + PM_OFFSET_SEC
        val days = local / 86_400
        val tod = local % 86_400
        val h = tod / 3600
        val m = (tod % 3600) / 60
        val s = tod % 60
        val (y, mo, d) = civilFromDays(days)
        return String.format(Locale.US, "%04d-%02d-%02d %02d:%02d:%02d", y, mo, d, h, m, s)
    }

    fun formatDurationSeconds(totalSec: Long): String {
        val sec = totalSec.coerceAtLeast(0)
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) {
            String.format(Locale.US, "%dh %dm", h, m)
        } else if (m > 0) {
            String.format(Locale.US, "%dm %ds", m, s)
        } else {
            String.format(Locale.US, "%ds", s)
        }
    }

    internal fun civilFromDays(z: Long): Triple<Int, Int, Int> {
        var days = z + 719_468
        val era = if (days >= 0) days / 146_097 else (days - 146_096) / 146_097
        val doe = days - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val y = (yoe + era * 400).toInt()
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val mo = (mp + if (mp < 10) 3 else -9).toInt()
        val year = if (mo <= 2) y + 1 else y
        return Triple(year, mo, d)
    }
}