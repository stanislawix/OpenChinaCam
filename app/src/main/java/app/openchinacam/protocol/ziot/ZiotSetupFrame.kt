package app.openchinacam.protocol.ziot

class ZiotProtocolException(message: String) : Exception(message)

/** Frame: 86 86 | len u16 (=plen+5) | cmd u16 | plen u16 | payload | xor | 0D. See re/PROTOCOL.md §1. */
object ZiotSetupFrame {
    private const val CMD_SET_WIFI = 0x0001

    fun encode(ssid: String, password: String, server: String, tzMinutes: Int): ByteArray {
        val p = byteArrayOf(0x00, 0x01) + lp(ssid) + lp(password) + lp(server) +
            byteArrayOf((tzMinutes shr 8).toByte(), tzMinutes.toByte())
        val body = byteArrayOf(
            0x86.toByte(), 0x86.toByte(),
            ((p.size + 5) shr 8).toByte(), (p.size + 5).toByte(),
            (CMD_SET_WIFI shr 8).toByte(), CMD_SET_WIFI.toByte(),
            (p.size shr 8).toByte(), p.size.toByte(),
        ) + p
        return body + byteArrayOf(body.fold(0) { a, b -> a xor b.toInt() }.toByte(), 0x0D)
    }

    /** Returns the camera UID from the first frame of [reply]; trailing bytes are ignored. */
    fun decodeUid(reply: ByteArray): String {
        fun u8(i: Int) = reply[i].toInt() and 0xFF
        fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
        if (reply.size < 10) throw ZiotProtocolException("reply too short: ${reply.size} bytes")
        if (u8(0) != 0x86 || u8(1) != 0x86) throw ZiotProtocolException("bad magic")
        val plen = u16(6)
        val end = 8 + plen // index of xor byte
        if (reply.size < end + 2) throw ZiotProtocolException("truncated reply")
        if (reply.take(end).fold(0) { a, b -> a xor b.toInt() } and 0xFF != u8(end)) throw ZiotProtocolException("bad xor")
        if (u8(end + 1) != 0x0D) throw ZiotProtocolException("missing 0D terminator")
        if (u16(4) != 0) throw ZiotProtocolException("unexpected cmd ${u16(4)}")
        if (plen < 4 || u8(8) != 0x80 || u8(9) != 0x01) throw ZiotProtocolException("unexpected payload")
        val n = u16(10)
        if (4 + n > plen) throw ZiotProtocolException("uid length exceeds payload")
        return String(reply, 12, n, Charsets.UTF_8)
    }

    private fun lp(s: String): ByteArray {
        val b = s.toByteArray(Charsets.UTF_8)
        require(b.size <= 255) { "field too long: ${b.size} bytes" }
        return byteArrayOf(b.size.toByte()) + b
    }
}
