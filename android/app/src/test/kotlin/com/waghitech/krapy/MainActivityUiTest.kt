package com.waghitech.krapy

import android.view.View
import android.widget.TextView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityUiTest {
    @Test
    fun idleShowsScanAndStatusWithoutPhoneId() {
        val app = RuntimeEnvironment.getApplication()
        val phoneId = Peers(app).phoneId()
        val activity = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
            .get()
        val texts = mutableListOf<String>()
        collectText(activity.window.decorView, texts)
        val blob = texts.joinToString("\n")
        assertTrue(blob.contains(app.getString(R.string.action_scan_connect)))
        assertTrue(blob.contains(app.getString(R.string.status_not_connected)))
        assertFalse(blob.contains(phoneId))
    }

    private fun collectText(view: View, out: MutableList<String>) {
        if (view is TextView) {
            val t = view.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty()) out.add(t)
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                collectText(view.getChildAt(i), out)
            }
        }
    }
}