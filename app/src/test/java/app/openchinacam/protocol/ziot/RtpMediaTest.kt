package app.openchinacam.protocol.ziot

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RtpMediaTest {
    private val jpeg = ByteArray(3000) { (it * 7).toByte() }.also {
        it[0] = 0xFF.toByte(); it[1] = 0xD8.toByte(); it[2998] = 0xFF.toByte(); it[2999] = 0xD9.toByte()
    }

    private fun rtp(pt: Int, marker: Boolean, ts: Int, payload: ByteArray): ByteArray {
        val h = ByteArray(12)
        h[0] = 0x80.toByte(); h[1] = (pt or if (marker) 0x80 else 0).toByte()
        for (i in 0..3) h[4 + i] = (ts shr (24 - 8 * i)).toByte()
        return h + payload
    }

    private fun frag(off: Int, data: ByteArray, q: Int = 255, first: Boolean = false, ts: Int = 1000, marker: Boolean = false): ByteArray {
        val jh = byteArrayOf(0, (off shr 16).toByte(), (off shr 8).toByte(), off.toByte(), 1, q.toByte(), 80, 60)
        val qt = if (first && q >= 128) byteArrayOf(0, 0, 0, 128.toByte()) + ByteArray(128) else ByteArray(0)
        return rtp(26, marker, ts, jh + qt + data)
    }

    private fun frags(ts: Int = 1000) = listOf(
        frag(0, jeg(0, 1400), first = true, ts = ts),
        frag(1400, jeg(1400, 2800), ts = ts),
        frag(2800, jeg(2800, 3000), ts = ts, marker = true))

    private fun jeg(a: Int, b: Int) = jpeg.copyOfRange(a, b)
    private fun RtpAssembler.pushAll(l: List<ByteArray>) = l.map { push(it, it.size) }

    @Test fun inOrder() {
        val out = RtpAssembler().pushAll(frags())
        assertNull(out[0]); assertNull(out[1])
        assertArrayEquals(jpeg, (out[2] as RtpOut.Jpeg).bytes)
    }

    @Test fun markerFirstDropsFrame() {
        val f = frags()
        val a = RtpAssembler()
        assertNull(a.push(f[2], f[2].size)) // marker with 0 and 1400 missing
        assertNull(a.push(f[0], f[0].size)); assertNull(a.push(f[1], f[1].size))
    }

    @Test fun reorderedBeforeMarker() {
        val f = frags()
        val m = f[2].copyOf().also { it[1] = 26 }
        val a = RtpAssembler()
        a.push(m, m.size); a.push(f[0], f[0].size)
        val last = f[1].copyOf().also { it[1] = (26 or 0x80).toByte() }
        assertArrayEquals(jpeg, (a.push(last, last.size) as RtpOut.Jpeg).bytes)
    }

    @Test fun missingMiddleDropsThenRecovers() {
        val a = RtpAssembler()
        val f = frags()
        a.push(f[0], f[0].size)
        assertNull(a.push(f[2], f[2].size))
        val g = frags(2000)
        val out = a.pushAll(g)
        assertArrayEquals(jpeg, (out[2] as RtpOut.Jpeg).bytes)
    }

    @Test fun notJpeg() {
        val p = frag(0, ByteArray(50), first = true, marker = true)
        assertNull(RtpAssembler().push(p, p.size))
    }

    @Test fun audio() {
        val p = rtp(0, false, 0, byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), (RtpAssembler().push(p, p.size) as RtpOut.Audio).ulaw)
    }

    @Test fun badPackets() {
        assertNull(RtpAssembler().push(ByteArray(11), 11))
        val p = rtp(0, false, 0, byteArrayOf(1)).also { it[0] = 0x40 }
        assertNull(RtpAssembler().push(p, p.size))
    }

    @Test fun oversizeDropped() {
        val a = RtpAssembler()
        var off = 0
        repeat(300) { a.push(frag(off, ByteArray(1000), ts = 5), 8 + 12 + 1000); off += 1000 }
        val p = frag(off, ByteArray(10), ts = 5, marker = true)
        assertNull(a.push(p, p.size))
    }
}
