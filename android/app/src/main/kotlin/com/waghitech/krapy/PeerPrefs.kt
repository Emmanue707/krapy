package com.waghitech.krapy

import android.content.Context

object PeerPrefs {
    private const val PREFS = "krapy_peer_prefs"

    fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun keyPreset(peerId: String) = "preset_$peerId"
    private fun keyLastAt(peerId: String) = "last_at_$peerId"
    private fun keyLastSec(peerId: String) = "last_sec_$peerId"

    fun preset(ctx: Context, peerId: String): Int {
        val v = prefs(ctx).getInt(keyPreset(peerId), SessionPrefs.PRESET_BALANCED)
        return v.coerceIn(SessionPrefs.PRESET_SMOOTH, SessionPrefs.PRESET_SHARP)
    }

    fun setPreset(ctx: Context, peerId: String, preset: Int) {
        val id = preset.coerceIn(SessionPrefs.PRESET_SMOOTH, SessionPrefs.PRESET_SHARP)
        prefs(ctx).edit().putInt(keyPreset(peerId), id).apply()
    }

    fun forget(ctx: Context, peerId: String) {
        prefs(ctx).edit()
            .remove(keyPreset(peerId))
            .remove(keyLastAt(peerId))
            .remove(keyLastSec(peerId))
            .apply()
    }

    fun recordSessionEnd(ctx: Context, peerId: String, startedAtMs: Long, endedAtMs: Long) {
        if (startedAtMs <= 0 || endedAtMs < startedAtMs) return
        val sec = (endedAtMs - startedAtMs) / 1000
        prefs(ctx).edit()
            .putLong(keyLastAt(peerId), endedAtMs)
            .putLong(keyLastSec(peerId), sec.coerceAtLeast(1))
            .apply()
    }

    fun lastConnectedAtMs(ctx: Context, peerId: String): Long =
        prefs(ctx).getLong(keyLastAt(peerId), 0L)

    fun lastSessionSeconds(ctx: Context, peerId: String): Long =
        prefs(ctx).getLong(keyLastSec(peerId), 0L)

    fun historyLine(ctx: Context, peerId: String): String? {
        val at = lastConnectedAtMs(ctx, peerId)
        if (at <= 0L) return null
        val sec = lastSessionSeconds(ctx, peerId)
        val whenStr = PmTime.formatEpochMs(at)
        val dur = if (sec > 0) PmTime.formatDurationSeconds(sec) else null
        return if (dur != null) "last $whenStr PGT · $dur" else "last $whenStr PGT"
    }
}