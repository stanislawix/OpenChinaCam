package app.openchinacam.media

object G711 {
    fun ulawToPcm(b: Int): Short {
        val u = b.inv() and 0xFF
        val t = (((u and 0x0F) shl 3) + 0x84) shl ((u and 0x70) shr 4)
        return (if (u and 0x80 != 0) 0x84 - t else t - 0x84).toShort()
    }

    // port of fakesig.alaw_encode
    fun pcmToAlaw(s: Int): Int {
        val sign = if (s >= 0) 0x80 else 0
        val v = minOf(if (s < 0) -s - 1 else s, 32767) shr 3
        val seg: Int
        val mant: Int
        if (v < 32) { seg = 0; mant = v shr 1 } else {
            seg = 32 - Integer.numberOfLeadingZeros(v) - 5
            mant = (v shr seg) and 0x0F
        }
        return ((seg shl 4) or mant or sign) xor 0x55
    }

    /** 40 ms frame (320 bytes) from pcm[from..], padded with D5 (A-law silence). */
    fun alawFrame(pcm: ShortArray, from: Int): ByteArray =
        ByteArray(320) { i -> (if (from + i < pcm.size) pcmToAlaw(pcm[from + i].toInt()) else 0xD5).toByte() }
}
