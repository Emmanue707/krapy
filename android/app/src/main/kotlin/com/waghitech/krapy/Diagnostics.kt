package com.waghitech.krapy

import android.content.Context
import android.media.MediaCodecList
import android.os.Build

object Diagnostics {
    fun buildText(context: Context): String {
        val sb = StringBuilder()
        val dev = CrashLog.deviceFrom(context)
        sb.append("krapy diagnostics\n")
        sb.append("version ").append(dev.versionName).append(" (").append(dev.versionCode).append(")\n")
        sb.append(dev.manufacturer).append(" ").append(dev.model).append(" api ").append(dev.sdkInt).append("\n")
        sb.append("encoder ").append(h264EncoderName()).append("\n")
        sb.append("mirroring ").append(SessionState.mirroring).append("\n")
        val active = MirrorService.activePeerName
        if (active != null) sb.append("peer ").append(active).append("\n")
        sb.append('\n')
        val crash = CrashLog.readFile(context)
        if (crash != null) {
            sb.append("--- crash log ---\n")
            sb.append(crash)
            if (!crash.endsWith('\n')) sb.append('\n')
        } else {
            sb.append("no crash log on disk\n")
        }
        return sb.toString()
    }

    fun h264EncoderName(): String {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            list.codecInfos
                .firstOrNull { info ->
                    info.isEncoder && info.supportedTypes.any { it.equals("video/avc", ignoreCase = true) }
                }
                ?.name ?: "unknown"
        } catch (_: Exception) {
            "unknown"
        }
    }
}