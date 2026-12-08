package app.openchinacam.protocol.ziot

data class SignalFrame(val cmd: Int, val seq: Int, val uid: String, val data: ByteArray)

private fun xor(b: ByteArray, from: Int, end: Int): Byte {
    var x = 0
    for (i in from until end) x = x xor b[i].toInt()
    return x.toByte()
}

/** Frame: 86 86 | cmd u16 | len u16 (=12+data) | seq u16 | 00 0C | UID[12] | data | xor | 0D. See re/PROTOCOL.md §2. */
fun encodeSignal(f: SignalFrame): ByteArray {
    val uid = f.uid.toByteArray(Charsets.US_ASCII)
    require(uid.size == 12) { "uid must be 12 ASCII bytes" }
    val len = 12 + f.data.size
    val body = byteArrayOf(
        0x86.toByte(), 0x86.toByte(), (f.cmd shr 8).toByte(), f.cmd.toByte(),
        (len shr 8).toByte(), len.toByte(), (f.seq shr 8).toByte(), f.seq.toByte(), 0x00, 0x0C,
    ) + uid + f.data
    return body + byteArrayOf(xor(body, 0, body.size), 0x0D)
}

/** Stateful stream parser; mirrors fakesig.parse: bad xor / missing 0D drops 2 bytes and rescans for 86 86. */
class SignalParser {
    private var buf = ByteArray(0)

    fun feed(bytes: ByteArray, n: Int = bytes.size): List<SignalFrame> {
        val out = ArrayList<SignalFrame>()
        buf += bytes.copyOf(n)
        var pos = 0
        while (true) {
            var i = pos
            while (i + 1 < buf.size && !(buf[i] == M && buf[i + 1] == M)) i++
            if (i + 1 >= buf.size) { // no magic left; keep a trailing lone 0x86 (a split magic)
                pos = if (buf.isNotEmpty() && buf.last() == M) buf.size - 1 else buf.size
                break
            }
            pos = i
            if (buf.size - pos < 10) break
            val len = u16(pos + 4)
            if (len > 4096 || len < 12) { pos += 2; continue }
            val total = 10 + len + 2
            if (buf.size - pos < total) break
            val end = pos + total - 2
            if (xor(buf, pos, end) == buf[end] && buf[end + 1] == 0x0D.toByte()) {
                out += SignalFrame(
                    u16(pos + 2), u16(pos + 6), String(buf, pos + 10, 12, Charsets.US_ASCII),
                    buf.copyOfRange(pos + 22, end),
                )
                pos += total
            } else pos += 2
        }
        buf = buf.copyOfRange(pos, buf.size)
        if (buf.size > MAX_BUF) buf = ByteArray(0)
        return out
    }

    private fun u16(i: Int) = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)

    private companion object {
        const val MAX_BUF = 64 * 1024
        val M = 0x86.toByte()
    }
}

object Ziot {
    const val TOKEN = "a1e47b2cd5a90cbe31f7" // any 20 hex chars; the camera does not validate it
    const val OP_START = 0x13
    const val OP_STOP = 0x14
    const val OP_UP = 0x0e
    const val OP_DOWN = 0x0f
    const val OP_LEFT = 0x10
    const val OP_RIGHT = 0x11
    const val OP_PTZ_STOP = 0x12
    const val OP_NIGHT = 0x07
    const val OP_LIGHT = 0x15
    /** Camera only stores it (state id 06); the client flips the picture. */
    const val OP_FLIP = 0x08
    const val OP_MIRROR = 0x09
    const val OP_QUALITY = 0x16
    const val ID_NIGHT = 5
    const val ID_LIGHT = 8
    const val ID_FLIP = 6
    const val ID_MIRROR = 7
    const val ID_STREAM = 3

    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun padded(s: String, n: Int) = s.toByteArray(Charsets.US_ASCII).copyOf(n)

    /** Data of the 0x8000 reply: ack seq, relay endpoints (RTSP 554, RTP 10000, :13478, signalling 8885). */
    fun registerReply(ackSeq: Int, ip: String, rtpPort: Int = 10000, mediaPort: Int = 8885): ByteArray =
        u16(ackSeq) + padded(ip, 20) + u16(554) + u16(rtpPort) + padded(ip, 32) + u16(13478) + padded(ip, 32) + u16(mediaPort)

    fun ack(ackSeq: Int, cmd: Int): ByteArray = u16(ackSeq) + u16(cmd) + byteArrayOf(0)

    fun time(unixSec: Long): ByteArray = u16((unixSec shr 16).toInt()) + u16(unixSec.toInt())

    /** 0x8301 data: op u8 | arg len u16be | arg. */
    fun control(op: Int, arg: String = ""): ByteArray {
        val a = arg.toByteArray(Charsets.US_ASCII)
        return byteArrayOf(op.toByte()) + u16(a.size) + a
    }

    /** 0x0004 payload: count u8, then count x (id u16be, value u16be); incomplete pairs are dropped. */
    fun parseState(data: ByteArray): Map<Int, Int> {
        if (data.isEmpty()) return emptyMap()
        fun u(i: Int) = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
        val m = LinkedHashMap<Int, Int>()
        for (i in 0 until (data[0].toInt() and 0xFF)) if (data.size >= 5 + i * 4) m[u(1 + i * 4)] = u(3 + i * 4)
        return m
    }
}
