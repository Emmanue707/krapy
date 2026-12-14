package com.waghitech.krapy

import org.junit.Assert.assertEquals
import org.junit.Test

class PmTimeTest {
    @Test
    fun epochZeroUtcIsTenAmPm() {
        assertEquals("1970-01-01 10:00:00", PmTime.formatEpochSec(0))
    }

    @Test
    fun durationFormats() {
        assertEquals("45s", PmTime.formatDurationSeconds(45))
        assertEquals("2m 5s", PmTime.formatDurationSeconds(125))
        assertEquals("1h 0m", PmTime.formatDurationSeconds(3600))
    }
}