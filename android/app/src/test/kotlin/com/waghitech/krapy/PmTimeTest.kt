package com.waghitech.krapy

import org.junit.Assert.assertEquals
import org.junit.Test

class PmTimeTest {
    @Test
    fun epochZeroUtcIsTenAmPm() {
        assertEquals("1970-01-01 10:00:00", PmTime.formatEpochSec(0))
    }

    @Test
    fun civilDateMatchesRustEpoch() {
        val (y, mo, d) = PmTime.civilFromDays(0)
        assertEquals(1970, y)
        assertEquals(1, mo)
        assertEquals(1, d)
    }

    @Test
    fun durationFormats() {
        assertEquals("45s", PmTime.formatDurationSeconds(45))
        assertEquals("2m 5s", PmTime.formatDurationSeconds(125))
        assertEquals("1h 0m", PmTime.formatDurationSeconds(3600))
    }

    @Test
    fun lastUsedFriendlyToday() {
        val eventMs = 1_767_000_120_000L
        val nowMs = 1_767_000_520_000L
        assertEquals("today, 7:22 PM", PmTime.formatLastUsedFriendly(eventMs, nowMs))
    }

    @Test
    fun lastUsedFriendlyYesterday() {
        val eventMs = 1_766_913_720_000L
        val nowMs = 1_767_000_520_000L
        assertEquals("yesterday, 7:22 PM", PmTime.formatLastUsedFriendly(eventMs, nowMs))
    }

    @Test
    fun lastUsedFriendlyOlderDate() {
        val eventMs = 1_767_000_120_000L
        val nowMs = eventMs + 10 * 86_400_000L
        assertEquals("29 Dec, 7:22 PM", PmTime.formatLastUsedFriendly(eventMs, nowMs))
    }
}