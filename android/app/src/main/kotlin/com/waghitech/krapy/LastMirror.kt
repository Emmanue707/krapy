package com.waghitech.krapy

import android.content.Context

object LastMirror {
    private const val PREFS = "krapy_last_mirror"
    private const val KEY_PEER = "peer_id"

    fun setPeerId(ctx: Context, peerId: String) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PEER, peerId)
            .apply()
    }

    fun peerId(ctx: Context): String? =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PEER, null)
            ?.takeIf { it.isNotEmpty() }
}