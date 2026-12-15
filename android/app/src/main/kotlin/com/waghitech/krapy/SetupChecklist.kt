package com.waghitech.krapy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
object SetupChecklist {
    enum class ItemId {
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
    private const val KEY_DISMISSED = "dismissed"

    fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun markCaptureOk(ctx: Context) = Unit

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
        return listOf(
            Row(
                ItemId.NOTIFICATIONS,
                ctx.getString(R.string.setup_notif_title),
                ctx.getString(R.string.setup_notif_body),
                notifDone,
            ),
            Row(
                ItemId.ACCESSIBILITY,
                ctx.getString(R.string.setup_remote_title),
                ctx.getString(R.string.setup_remote_body),
                accDone,
            ),
            Row(
                ItemId.BATTERY,
                ctx.getString(R.string.setup_battery_title),
                ctx.getString(R.string.setup_battery_body),
                batteryDone,
            ),
        )
    }

    fun restrictedSettingsHint(ctx: Context): String =
        ctx.getString(R.string.setup_restricted_hint)
}