package com.waghitech.krapy

import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException

class LinkErrorsTest {
    @Test
    fun connectException() {
        val msg = LinkErrors.describe(ConnectException(), "10.0.0.5", 27183)
        assertTrue(msg.startsWith("nothing listening"))
    }

    @Test
    fun timeout() {
        val msg = LinkErrors.describe(SocketTimeoutException(), "10.0.0.5", 27183)
        assertTrue(msg.contains("no answer"))
    }

    @Test
    fun noRoute() {
        val msg = LinkErrors.describe(NoRouteToHostException(), "10.0.0.5", 27183)
        assertTrue(msg.contains("no route"))
    }
}