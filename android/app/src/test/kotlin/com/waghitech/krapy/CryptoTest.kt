package com.waghitech.krapy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class CryptoTest {
    private fun hex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) {
            out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    @Test
    fun protocolVectors() {
        val k = ByteArray(32) { it.toByte() }
        val salt = "krapy-v1".toByteArray(StandardCharsets.UTF_8)
        val infoPair = "pair".toByteArray(StandardCharsets.UTF_8)
        val s = Hkdf.sha256(k, salt, infoPair, 32)
        assertArrayEquals(
            hex("652e39ae96eb24d8546fe67d80acb68c9710e974f062d7c4486e0be6657fb38b"),
            s,
        )
        val nonceP = ByteArray(16) { 1 }
        val nonceD = ByteArray(16) { 2 }
        val keys = SessionKeys.derive(s, nonceP, nonceD)
        assertArrayEquals(
            hex("c14af774e5c109ed4ef46e6b15c8718ac80b0d50eeb8f754def92a441e6fb3b4"),
            keys.tcpP2d,
        )
        assertArrayEquals(
            hex("f8ce0d3e603791fe2648a067c98a537969b190eb20a9379c20dd3e4d5f06ac7b"),
            keys.udpD2p,
        )
        val sealed = Sealer(keys.tcpP2d).sealTcp("krapy".toByteArray(StandardCharsets.UTF_8))
        assertArrayEquals(
            hex("0000000000000000d483e26a1b70807bc388d46700f5be3dac1fe382e4"),
            sealed,
        )
    }

    @Test
    fun sealOpenRoundtrip() {
        val key = ByteArray(32) { 7 }
        val seal = Sealer(key)
        val open = Opener(key)
        val pt = "hello control".toByteArray(StandardCharsets.UTF_8)
        val out = open.openTcp(seal.sealTcp(pt))
        assertArrayEquals(pt, out)
    }

    @Test(expected = CryptoException::class)
    fun tamperRejected() {
        val key = ByteArray(32) { 1 }
        val seal = Sealer(key)
        val open = Opener(key)
        val wire = seal.sealTcp(byteArrayOf('x'.code.toByte()))
        wire[10] = (wire[10].toInt() xor 0xff).toByte()
        open.openTcp(wire)
    }

    @Test(expected = CryptoException::class)
    fun replayRejected() {
        val key = ByteArray(32) { 2 }
        val seal = Sealer(key)
        val open = Opener(key)
        val wire = seal.sealTcp(byteArrayOf('a'.code.toByte()))
        open.openTcp(wire)
        open.openTcp(wire)
    }

    @Test(expected = CryptoException::class)
    fun oldCounterRejected() {
        val key = ByteArray(32) { 3 }
        val seal = Sealer(key)
        val open = Opener(key)
        var saved: ByteArray? = null
        for (i in 0 until 1040) {
            val wire = seal.sealTcp(byteArrayOf('z'.code.toByte()))
            if (i == 5) {
                saved = wire
                continue
            }
            open.openTcp(wire)
        }
        open.openTcp(saved!!)
    }

    private fun forgedTcpWire(counter: ULong, key: ByteArray): ByteArray {
        val seal = Sealer(key)
        val good = seal.sealTcp(byteArrayOf('x'.code.toByte()))
        val wire = good.copyOf()
        val cb = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(counter.toLong()).array()
        System.arraycopy(cb, 0, wire, 0, 8)
        wire[8] = 0xAB.toByte()
        return wire
    }

    private fun forgedUdpWire(counter: ULong, key: ByteArray): ByteArray {
        val seal = Sealer(key)
        val header = ByteArray(9) { if (it == 0) 1 else 0 }
        val good = seal.sealUdp(header, byteArrayOf('y'.code.toByte()))
        val wire = good.copyOf()
        val cb = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(counter.toLong()).array()
        System.arraycopy(cb, 0, wire, 1, 8)
        wire[9] = 0xCD.toByte()
        return wire
    }

    private fun openTcpErr(open: Opener, wire: ByteArray): CryptoError? =
        try {
            open.openTcp(wire)
            null
        } catch (e: CryptoException) {
            e.error
        }

    private fun openUdpErr(open: Opener, wire: ByteArray): CryptoError? =
        try {
            open.openUdp(wire)
            null
        } catch (e: CryptoException) {
            e.error
        }

    @Test
    fun tamperHighCounterDoesNotPoisonStateTcp() {
        val key = ByteArray(32) { 10 }
        val seal = Sealer(key)
        val open = Opener(key)
        open.openTcp(seal.sealTcp("valid0".toByteArray(StandardCharsets.UTF_8)))

        assertEquals(CryptoError.Tamper, openTcpErr(open, forgedTcpWire(ULong.MAX_VALUE, key)))
        assertArrayEquals(
            "valid1".toByteArray(StandardCharsets.UTF_8),
            open.openTcp(seal.sealTcp("valid1".toByteArray(StandardCharsets.UTF_8))),
        )

        val high = seal.counter().toULong()
        assertEquals(CryptoError.Tamper, openTcpErr(open, forgedTcpWire(high + 5000u, key)))
        assertArrayEquals(
            "valid2".toByteArray(StandardCharsets.UTF_8),
            open.openTcp(seal.sealTcp("valid2".toByteArray(StandardCharsets.UTF_8))),
        )
    }

    @Test
    fun tamperHighCounterDoesNotPoisonStateUdp() {
        val key = ByteArray(32) { 11 }
        val seal = Sealer(key)
        val open = Opener(key)
        val header = ByteArray(9) { if (it == 0) 2 else 0 }
        open.openUdp(seal.sealUdp(header, "v0".toByteArray(StandardCharsets.UTF_8)))

        assertEquals(CryptoError.Tamper, openUdpErr(open, forgedUdpWire(ULong.MAX_VALUE, key)))
        val header1 = header.copyOf()
        ByteBuffer.wrap(header1, 1, 8).order(ByteOrder.BIG_ENDIAN).putLong(seal.counter())
        assertArrayEquals(
            "v1".toByteArray(StandardCharsets.UTF_8),
            open.openUdp(seal.sealUdp(header1, "v1".toByteArray(StandardCharsets.UTF_8))),
        )
    }

    @Test
    fun outOfOrderWithinWindow() {
        val key = ByteArray(32) { 12 }
        val seal = Sealer(key)
        val open = Opener(key)
        val wires = ArrayList<ByteArray>()
        repeat(1025) {
            wires.add(seal.sealTcp(byteArrayOf('o'.code.toByte())))
        }
        open.openTcp(wires[1024])
        for (behind in listOf(64uL, 128uL, 512uL, 1023uL)) {
            val idx = 1024 - behind.toInt()
            open.openTcp(wires[idx])
        }
        assertEquals(CryptoError.OldCounter, openTcpErr(open, wires[0]))
        for (behind in listOf(128uL, 512uL)) {
            val idx = 1024 - behind.toInt()
            assertEquals(CryptoError.Replay, openTcpErr(open, wires[idx]))
        }
    }

    @Test
    fun counterJumpsShiftBitmap() {
        val key = ByteArray(32) { 13 }
        val seal = Sealer(key)
        val open = Opener(key)
        open.openTcp(seal.sealTcp("j0".toByteArray(StandardCharsets.UTF_8)))
        var high = 0uL
        for (shift in listOf(64uL, 128uL, 512uL, 1023uL, 1024uL)) {
            val target = high + shift
            while (seal.counter().toULong() < target) {
                seal.sealTcp(byteArrayOf('p'.code.toByte()))
            }
            open.openTcp(seal.sealTcp("jump".toByteArray(StandardCharsets.UTF_8)))
            high = target
        }
    }
}