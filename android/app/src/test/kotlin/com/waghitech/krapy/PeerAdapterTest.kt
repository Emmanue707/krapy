package com.waghitech.krapy

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PeerAdapterTest {
    private fun peer(name: String, host: String) =
        Peer("f72cd30ccd34ad93", name, ByteArray(32), host, 27183, 0L)

    @Test
    fun rowShowsNameOnlyWhenNoHistory() {
        val ctx = RuntimeEnvironment.getApplication()
        val list = ListView(ctx)
        val adapter = PeerAdapter(ctx, listOf(peer("wcp", "192.168.100.234")), 0, 0) { }
        list.adapter = adapter
        val row = adapter.getView(0, null, list) as LinearLayout
        val textCol = row.getChildAt(0) as LinearLayout
        assertEquals("wcp", (textCol.getChildAt(0) as TextView).text.toString())
        assertEquals(View.GONE, (textCol.getChildAt(1) as TextView).visibility)
        assertEquals("Connect to wcp", row.contentDescription)
    }

    @Test
    fun listLaysOutWithRows() {
        val ctx = RuntimeEnvironment.getApplication()
        val list = ListView(ctx)
        list.adapter = PeerAdapter(ctx, listOf(peer("a", "10.0.0.2"), peer("b", "10.0.0.3")), 0, 0) { }
        list.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY),
        )
        list.layout(0, 0, 1080, 1920)
        assertEquals(2, list.childCount)
    }

    @Test
    fun rowShowsLastUsedWhenStored() {
        val ctx = RuntimeEnvironment.getApplication()
        val p = peer("hist", "10.0.0.9")
        val start = 1_767_000_000_000L
        PeerPrefs.recordSessionEnd(ctx, p.id, start, start + 60_000L)
        val row = PeerAdapter(ctx, listOf(p), 0, 0) { }.getView(0, null, ListView(ctx)) as LinearLayout
        val sub = (row.getChildAt(0) as LinearLayout).getChildAt(1) as TextView
        assertEquals(View.VISIBLE, sub.visibility)
        assertTrue(sub.text.toString().startsWith("Last used"))
        assertTrue(sub.text.toString().contains("AM") || sub.text.toString().contains("PM"))
    }

    @Test
    fun menuButtonHasContentDescription() {
        val ctx = RuntimeEnvironment.getApplication()
        val p = peer("menu", "10.0.0.1")
        val row = PeerAdapter(ctx, listOf(p), 0, 0) { }.getView(0, null, ListView(ctx)) as LinearLayout
        val menu = row.getChildAt(1) as Button
        assertEquals("Options for menu", menu.contentDescription)
    }
}