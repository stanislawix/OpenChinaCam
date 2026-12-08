package app.openchinacam.protocol.ziot

sealed interface RtpOut {
    class Jpeg(val bytes: ByteArray) : RtpOut
    class Audio(val ulaw: ByteArray) : RtpOut
}

/** Port of fakesig.Media.datagram_received: PT 26 = RTP/JPEG (camera sends whole JFIF files), PT 0 = audio. */
class RtpAssembler {
    private var ts = -1L
    private var size = 0
    private var parts = HashMap<Int, ByteArray>()

    fun push(packet: ByteArray, n: Int): RtpOut? {
        if (n < 12 || (packet[0].toInt() and 0xFF) shr 6 != 2) return null
        val pt = packet[1].toInt() and 0x7F
        val marker = packet[1].toInt() < 0
        val rts = ((packet[4].toLong() and 0xFF) shl 24) or ((packet[5].toLong() and 0xFF) shl 16) or
            ((packet[6].toLong() and 0xFF) shl 8) or (packet[7].toLong() and 0xFF)
        val start = 12 + (packet[0].toInt() and 15) * 4
        if (start > n) return null
        if (pt == 0) return RtpOut.Audio(packet.copyOfRange(start, n))
        if (pt != 26 || n < start + 8) return null
        fun u(i: Int) = packet[start + i].toInt() and 0xFF
        val off = (u(1) shl 16) or (u(2) shl 8) or u(3)
        var p = start + 8
        if (u(5) >= 128 && off == 0) {
            if (n < p + 4) return null
            p += 4 + ((packet[p + 2].toInt() and 0xFF) shl 8 or (packet[p + 3].toInt() and 0xFF))
            if (p > n) return null
        }
        if (p >= n) return null // empty fragment: nothing to assemble, must not grow the map
        if (rts != ts) { ts = rts; parts = HashMap(); size = 0 }
        size += n - p
        parts[off] = packet.copyOfRange(p, n)
        if (size > MAX_FRAME || parts.size > MAX_PARTS) { parts.clear(); size = 0; ts = -1; return null }
        if (!marker) return null
        val out = java.io.ByteArrayOutputStream()
        for (o in parts.keys.sorted()) {
            if (o != out.size()) { parts = HashMap(); return null }
            out.write(parts[o]!!)
        }
        parts = HashMap(); size = 0
        val d = out.toByteArray()
        return if (d.size > 2 && d[0] == 0xFF.toByte() && d[1] == 0xD8.toByte()) RtpOut.Jpeg(d) else null
    }

    private companion object { const val MAX_FRAME = 256 * 1024
        const val MAX_PARTS = 512 }
}

/** 0x8500 data: 08 + RTP header (PT 8, SSRC 0x00BC614E) + 320 bytes A-law. */
fun talkPacket(seq: Int, ts: Long, alaw: ByteArray): ByteArray {
    val h = byteArrayOf(0x08, 0x80.toByte(), 0x88.toByte(), (seq shr 8).toByte(), seq.toByte(),
        (ts shr 24).toByte(), (ts shr 16).toByte(), (ts shr 8).toByte(), ts.toByte(),
        0x00, 0xBC.toByte(), 0x61, 0x4E)
    return h + alaw
}
