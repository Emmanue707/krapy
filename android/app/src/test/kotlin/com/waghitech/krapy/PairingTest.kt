package com.waghitech.krapy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class PairingTest {
    private fun b64Url(bytes: ByteArray): String {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    @Test
    fun parseValid() {
        val k = ByteArray(32) { it.toByte() }
        val id = "0123456789abcdef"
        val uri = "krapy://pair?v=1&h=192.168.0.4&p=27183&k=${b64Url(k)}&id=$id&n=desk"
        val data = Pairing.parse(uri)
        assertEquals("192.168.0.4", data.host)
        assertEquals(27183, data.port)
        assertEquals(id, data.desktopId)
        assertEquals("desk", data.desktopName)
        assertEquals(32, data.secret.size)
        val salt = "krapy-v1".toByteArray(StandardCharsets.UTF_8)
        val info = "pair".toByteArray(StandardCharsets.UTF_8)
        assertArrayEquals(Hkdf.sha256(k, salt, info, 32), data.secret)
    }

    @Test(expected = PairingException::class)
    fun rejectBadVersion() {
        val k = b64Url(ByteArray(32))
        Pairing.parse("krapy://pair?v=2&h=h&p=1&k=$k&id=0123456789abcdef&n=x")
    }

    @Test(expected = PairingException::class)
    fun rejectShortKey() {
        val k = b64Url(ByteArray(16))
        Pairing.parse("krapy://pair?v=1&h=h&p=1&k=$k&id=0123456789abcdef&n=x")
    }

    @Test(expected = PairingException::class)
    fun rejectBadId() {
        val k = b64Url(ByteArray(32))
        Pairing.parse("krapy://pair?v=1&h=h&p=1&k=$k&id=short&n=x")
    }

    @Test
    fun parseConnectValid() {
        val id = "0123456789abcdef"
        val data = Pairing.parseConnect("krapy://connect?id=$id&h=127.0.0.1&p=27183")
        assertEquals(id, data.desktopId)
        assertEquals("127.0.0.1", data.host)
        assertEquals(27183, data.port)
    }

    @Test(expected = PairingException::class)
    fun parseConnectMissingId() {
        Pairing.parseConnect("krapy://connect?h=127.0.0.1&p=27183")
    }

    @Test(expected = PairingException::class)
    fun parseConnectBadPort() {
        Pairing.parseConnect("krapy://connect?id=0123456789abcdef&h=127.0.0.1&p=0")
    }

    @Test
    fun validateConnectLink() {
        val id = "0123456789abcdef"
        Pairing.validateAny("krapy://connect?id=$id&h=127.0.0.1&p=27183")
    }

    @Test(expected = PairingException::class)
    fun validateRejectsGarbage() {
        Pairing.validateAny("https://example.com")
    }

    @Test
    fun parseDesktopNameWithPlusAndPercent() {
        val k = b64Url(ByteArray(32))
        val id = "0123456789abcdef"
        val uri = "krapy://pair?v=1&h=10.0.0.2&p=27183&k=$k&id=$id&n=My+PC+%2B+50%25+off"
        assertEquals("My PC + 50% off", Pairing.parse(uri).desktopName)
    }

    @Test
    fun parseIgnoresTrailingNewline() {
        val k = b64Url(ByteArray(32))
        val id = "0123456789abcdef"
        val uri = "krapy://pair?v=1&h=192.168.0.4&p=27183&k=$k&id=$id&n=desk\n"
        assertEquals("desk", Pairing.parse(uri).desktopName)
    }
}