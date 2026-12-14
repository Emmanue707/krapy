package com.waghitech.krapy

import android.content.ComponentName
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class MirrorTileService : TileService() {
    override fun onStartListening() {
        refreshTile()
    }

    override fun onClick() {
        if (SessionState.mirroring) {
            startService(
                Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_DISCONNECT),
            )
            refreshTile()
            return
        }
        val peerId = LastMirror.peerId(this)
        val peer = peerId?.let { id -> Peers(this).list().firstOrNull { it.id == id } }
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_MIRROR_LAST, true)
            if (peer != null) putExtra(MainActivity.EXTRA_PEER_ID, peer.id)
        }
        startActivityAndCollapse(launch)
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val on = SessionState.mirroring
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "krapy"
        tile.contentDescription = if (on) "stop mirroring" else "mirror to last PC"
        tile.updateTile()
    }

    companion object {
        fun requestUpdate(context: android.content.Context) {
            try {
                requestListeningState(context, ComponentName(context, MirrorTileService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}