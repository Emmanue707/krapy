package com.waghitech.krapy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PeerPrefsTest {
    private val id = "0123456789abcdef"

    @Test
    fun unknownPeerUsesBalancedPreset() {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals(SessionPrefs.PRESET_BALANCED, PeerPrefs.preset(ctx, "missing"))
    }

    @Test
    fun presetRoundTrip() {
        val ctx = RuntimeEnvironment.getApplication()
        PeerPrefs.setPreset(ctx, id, SessionPrefs.PRESET_SHARP)
        assertEquals(SessionPrefs.PRESET_SHARP, PeerPrefs.preset(ctx, id))
    }

    @Test
    fun historyLineAfterSession() {
        val ctx = RuntimeEnvironment.getApplication()
        val start = 1_767_000_000_000L
        val end = start + 125_000L
        PeerPrefs.recordSessionEnd(ctx, id, start, end)
        val line = PeerPrefs.historyLine(ctx, id)
        assertEquals("last 2025-12-29 19:22:05 PGT · 2m 5s", line)
    }

    @Test
    fun forgetClearsHistory() {
        val ctx = RuntimeEnvironment.getApplication()
        val start = 1_767_000_000_000L
        PeerPrefs.recordSessionEnd(ctx, id, start, start + 1000L)
        PeerPrefs.forget(ctx, id)
        assertNull(PeerPrefs.historyLine(ctx, id))
    }
}