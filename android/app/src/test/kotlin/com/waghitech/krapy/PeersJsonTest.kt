package com.waghitech.krapy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PeersJsonTest {
    private fun secretB64(): String = Base64.getEncoder().encodeToString(ByteArray(32))

    @Test
    fun corruptJsonReturnsEmpty() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("krapy_peers", 0)
            .edit()
            .putString("peers", "not-json")
            .apply()
        assertTrue(Peers(ctx).list().isEmpty())
    }

    @Test
    fun renameUpdatesName() {
        val ctx = RuntimeEnvironment.getApplication()
        val secret = secretB64()
        val raw =
            """[{"id":"0123456789abcdef","name":"old","secret":"$secret","host":"10.0.0.1","port":27183,"lastSeen":0}]"""
        ctx.getSharedPreferences("krapy_peers", 0).edit().putString("peers", raw).apply()
        Peers(ctx).rename("0123456789abcdef", "new name")
        assertEquals("new name", Peers(ctx).list().single().name)
    }

    @Test
    fun skipsBadRowsKeepsGood() {
        val ctx = RuntimeEnvironment.getApplication()
        val good =
            """{"id":"0123456789abcdef","name":"desk","secret":"${secretB64()}","host":"10.0.0.1","port":27183,"lastSeen":0}"""
        val raw = "[{\"id\":\"x\"},$good]"
        ctx.getSharedPreferences("krapy_peers", 0).edit().putString("peers", raw).apply()
        val list = Peers(ctx).list()
        assertEquals(1, list.size)
        assertEquals("desk", list[0].name)
    }
}