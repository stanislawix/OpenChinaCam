package app.openchinacam.protocol.ziot

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ZiotSignalTest {
    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes() = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private val uid = "880012345678"

    @Test fun encodesTime() = assertEquals(
        "8686802100100002000c383830303132333435363738693745b01c0d",
        encodeSignal(SignalFrame(0x8021, 2, uid, Ziot.time(1765230000))).toHex())

    @Test fun encodesAck() = assertEquals(
        "8686800100110003000c3838303031323334353637380007000400940d",
        encodeSignal(SignalFrame(0x8001, 3, uid, Ziot.ack(7, 0x0004))).toHex())

    @Test fun encodesLightOn() = assertEquals(
        "8686830100100004000c38383030313233343536373815000131b70d",
        encodeSignal(SignalFrame(0x8301, 4, uid, Ziot.control(Ziot.OP_LIGHT, "1"))).toHex())

    @Test fun encodesUp() = assertEquals(
        "86868301000f0005000c3838303031323334353637380e0000820d",
        encodeSignal(SignalFrame(0x8301, 5, uid, Ziot.control(Ziot.OP_UP))).toHex())

    @Test fun registrationReply() {
        val f = encodeSignal(SignalFrame(0x8000, 2, uid, Ziot.registerReply(1, "192.168.0.23")))
        assertEquals(118, f.size)
        assertEquals(0xED, f[f.size - 2].toInt() and 0xFF)
    }

    @Test fun parsesState() {
        assertEquals(mapOf(5 to 1, 8 to 0, 3 to 2), Ziot.parseState("03000500010008000000030002".hexToBytes()))
        assertEquals(mapOf(5 to 1), Ziot.parseState("03000500010008".hexToBytes()))
    }

    private val a = SignalFrame(0x8021, 2, uid, Ziot.time(1765230000))
    private val b = SignalFrame(0x8301, 5, uid, Ziot.control(Ziot.OP_UP))
    private fun assertSame(want: List<SignalFrame>, got: List<SignalFrame>) {
        assertEquals(want.size, got.size)
        want.zip(got).forEach { (w, g) ->
            assertEquals(w.cmd, g.cmd); assertEquals(w.seq, g.seq); assertEquals(w.uid, g.uid)
            assertArrayEquals(w.data, g.data)
        }
    }

    @Test fun splitAtEveryOffset() {
        val all = encodeSignal(a) + encodeSignal(b)
        for (i in 0..all.size) {
            val p = SignalParser()
            assertSame(listOf(a, b), p.feed(all.copyOfRange(0, i)) + p.feed(all.copyOfRange(i, all.size)))
        }
    }

    @Test fun resyncsPastGarbageAndBadXor() {
        val bad = encodeSignal(a).also { it[it.size - 2] = (it[it.size - 2] + 1).toByte() }
        assertSame(listOf(b), SignalParser().feed(byteArrayOf(1, 2, 3) + bad + encodeSignal(b)))
    }

    @Test fun survivesOverflow() {
        val p = SignalParser()
        assertEquals(0, p.feed(ByteArray(70 * 1024)).size)
        assertSame(listOf(a), p.feed(encodeSignal(a)))
    }
}
