package com.waghitech.krapy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

object SetupChecklist {
    enum class ItemId {
        CAPTURE,
        NOTIFICATIONS,
        ACCESSIBILITY,
        BATTERY,
    }

    data class Row(
        val id: ItemId,
        val title: String,
        val detail: String,
        val done: Boolean,
    )

    private const val PREFS = "krapy_setup"
    private const val KEY_CAPTURE_OK = "capture_ok"
    private const val KEY_DISMISSED = "dismissed"

    fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun markCaptureOk(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_CAPTURE_OK, true).apply()
    }

    fun dismiss(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_DISMISSED, true).apply()
    }

    fun shouldShowCard(ctx: Context): Boolean {
        if (prefs(ctx).getBoolean(KEY_DISMISSED, false)) return false
        return rows(ctx).any { !it.done }
    }

    fun rows(ctx: Context): List<Row> {
        val notifDone = if (Build.VERSION.SDK_INT >= 33) {
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val accDone = InputService.InputBridge.enabled()
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val batteryDone = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        val captureDone = prefs(ctx).getBoolean(KEY_CAPTURE_OK, false) || SessionState.mirroring
        return listOf(
            Row(
                ItemId.CAPTURE,
                "Screen capture",
                "pick krapy when Android asks to share your screen",
                captureDone,
            ),
            Row(
                ItemId.NOTIFICATIONS,
                "Notifications",
                "pause and disconnect from the status shade",
                notifDone,
            ),
            Row(
                ItemId.ACCESSIBILITY,
                "Remote control",
                "optional: allow restricted settings, then turn on krapy in Accessibility",
                accDone,
            ),
            Row(
                ItemId.BATTERY,
                "Battery",
                "ignore battery optimizations so mirroring stays up on Wi‑Fi",
                batteryDone,
            ),
        )
    }

    fun restrictedSettingsHint(): String =
        "Settings > Apps > krapy > ⋮ menu > Allow restricted settings, then enable krapy under Accessibility."
}