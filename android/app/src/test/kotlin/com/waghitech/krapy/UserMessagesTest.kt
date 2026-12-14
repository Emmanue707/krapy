package com.waghitech.krapy

import org.junit.Assert.assertTrue
import org.junit.Test

class UserMessagesTest {
    @Test
    fun connectProblemAddsFirewallHint() {
        val out = UserMessages.connectProblem("nothing listening at 10.0.0.1:27183")
        assertTrue(out.contains("firewall"))
        assertTrue(out.contains("krapy pair"))
    }

    @Test
    fun pairingErrorExplainsEmpty() {
        val out = UserMessages.pairingError("empty uri")
        assertTrue(out.contains("krapy://"))
    }

    @Test
    fun captureDeniedMentionsTryAgain() {
        assertTrue(UserMessages.captureDenied().contains("try again"))
    }
}