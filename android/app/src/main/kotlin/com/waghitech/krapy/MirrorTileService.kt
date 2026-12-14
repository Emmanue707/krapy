package com.waghitech.krapy

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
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
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this,
                0,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launch)
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val on = SessionState.mirroring
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_title)
        tile.contentDescription =
            getString(if (on) R.string.tile_cd_stop else R.string.tile_cd_mirror_last)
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