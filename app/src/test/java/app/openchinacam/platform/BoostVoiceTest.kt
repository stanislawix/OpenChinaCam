package app.openchinacam.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostVoiceTest {
    @Test fun quietIsAmplifiedLoudSaturatesWithoutWrap() {
        val pcm = shortArrayOf(0, 100, -100, 20000, Short.MAX_VALUE, Short.MIN_VALUE)
        boostVoice(pcm, 6)
        assertEquals(0, pcm[0].toInt())
        assertEquals(600.0, pcm[1].toDouble(), 2.0)
        assertEquals(-600.0, pcm[2].toDouble(), 2.0)
        assertTrue(pcm[3] in 32000..32767)
        assertTrue(pcm[4] in 32000..32767)
        assertTrue(pcm[5] in -32767..-32000)
    }

    @Test fun gainOneLeavesSamplesAlone() {
        val pcm = shortArrayOf(100, Short.MIN_VALUE)
        boostVoice(pcm, 1)
        assertEquals(listOf<Short>(100, Short.MIN_VALUE), pcm.toList())
    }
}
