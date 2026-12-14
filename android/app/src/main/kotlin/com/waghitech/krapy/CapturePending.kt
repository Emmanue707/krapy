package com.waghitech.krapy

import android.os.Bundle

object CapturePending {
    private const val PEER_ID = "pending_peer_id"
    private const val HOST = "pending_host"
    private const val PORT = "pending_port"
    private const val RESUME = "pending_resume_capture"

    data class State(
        val peerId: String,
        val host: String?,
        val port: Int?,
        val resumeWhenReady: Boolean,
    )

    fun write(
        out: Bundle,
        peerId: String?,
        host: String?,
        port: Int?,
        resumeWhenReady: Boolean,
    ) {
        if (peerId == null) return
        out.putString(PEER_ID, peerId)
        if (host != null) out.putString(HOST, host)
        if (port != null && port in 1..65535) out.putInt(PORT, port)
        out.putBoolean(RESUME, resumeWhenReady)
    }

    fun read(bundle: Bundle?): State? {
        if (bundle == null) return null
        val id = bundle.getString(PEER_ID) ?: return null
        val portRaw = bundle.getInt(PORT, -1)
        val port = if (portRaw in 1..65535) portRaw else null
        return State(
            peerId = id,
            host = bundle.getString(HOST),
            port = port,
            resumeWhenReady = bundle.getBoolean(RESUME, false),
        )
    }
}