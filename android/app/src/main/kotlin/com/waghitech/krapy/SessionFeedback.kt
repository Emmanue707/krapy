package com.waghitech.krapy

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object SessionFeedback {
    enum class Kind { CONNECT, DISCONNECT }

    fun pulse(context: Context, kind: Kind) {
        val vibrator = vibrator(context) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ms = if (kind == Kind.CONNECT) 40L else 25L
            val amp = if (kind == Kind.CONNECT) 160 else 120
            vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(if (kind == Kind.CONNECT) 40L else 25L)
        }
    }

    fun statusTint(kind: Kind): Int = when (kind) {
        Kind.CONNECT -> 0xFF2E7D32.toInt()
        Kind.DISCONNECT -> 0xFFC62828.toInt()
    }

    private fun vibrator(context: Context): Vibrator? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            return mgr.defaultVibrator
        }
        @Suppress("DEPRECATION")
        return context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}