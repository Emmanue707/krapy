package com.waghitech.krapy

import org.junit.Assert.assertNotEquals
import org.junit.Test

class SessionFeedbackTest {
    @Test
    fun connectAndDisconnectTintsDiffer() {
        val c = SessionFeedback.statusTint(SessionFeedback.Kind.CONNECT)
        val d = SessionFeedback.statusTint(SessionFeedback.Kind.DISCONNECT)
        assertNotEquals(c, d)
    }
}