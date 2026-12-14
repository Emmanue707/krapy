package com.waghitech.krapy

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionStateTest {
    @Test
    fun statsLineFormatsZeros() {
        val line = SessionState.statsLine(SessionState.Snap(fps = 0, latencyMs = 0, bitrateBps = 0))
        assertEquals("0 fps · 0 ms · 0.0 Mbps", line)
    }
}