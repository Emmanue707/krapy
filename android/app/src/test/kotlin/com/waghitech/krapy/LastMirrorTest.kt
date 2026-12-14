package com.waghitech.krapy

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LastMirrorTest {
    @Test
    fun peerIdRoundTrip() {
        val ctx = RuntimeEnvironment.getApplication()
        LastMirror.setPeerId(ctx, "abcd")
        assertEquals("abcd", LastMirror.peerId(ctx))
    }
}