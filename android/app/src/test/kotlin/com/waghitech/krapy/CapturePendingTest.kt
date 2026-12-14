package com.waghitech.krapy

import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CapturePendingTest {
    @Test
    fun roundTrip() {
        val b = Bundle()
        CapturePending.write(b, "0123456789abcdef", "192.168.0.2", 27183, true)
        val s = CapturePending.read(b)
        requireNotNull(s)
        assertEquals("0123456789abcdef", s.peerId)
        assertEquals("192.168.0.2", s.host)
        assertEquals(27183, s.port)
        assertEquals(true, s.resumeWhenReady)
    }

    @Test
    fun missingPeerId() {
        assertNull(CapturePending.read(Bundle()))
    }
}