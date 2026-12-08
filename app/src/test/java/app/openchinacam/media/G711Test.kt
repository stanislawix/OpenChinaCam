package app.openchinacam.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import app.openchinacam.protocol.ziot.talkPacket
import org.junit.Test

class G711Test {
    @Test fun ulaw() {
        assertEquals(0, G711.ulawToPcm(0xFF).toInt())
        assertEquals(-32124, G711.ulawToPcm(0x00).toInt())
        assertEquals(32124, G711.ulawToPcm(0x80).toInt())
    }

    @Test fun alaw() = assertArrayEquals(
        intArrayOf(0xD5, 0xFA, 0x7A, 0xAA, 0x2A),
        intArrayOf(0, 1000, -1000, 32767, -32768).map { G711.pcmToAlaw(it) }.toIntArray())

    @Test fun frame() {
        val f = G711.alawFrame(ShortArray(100), 0)
        assertEquals(320, f.size)
        assertEquals(0xD5.toByte(), f.last())
    }

    @Test fun talk() {
        val p = talkPacket(1, 0, ByteArray(320))
        assertEquals(333, p.size)
        assertEquals("08808800010000000000bc614e", p.take(13).joinToString("") { "%02x".format(it) })
    }
}
