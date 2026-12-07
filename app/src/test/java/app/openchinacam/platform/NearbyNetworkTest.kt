package app.openchinacam.platform

import app.openchinacam.driver.CameraFamily
import org.junit.Assert.*
import org.junit.Test

class NearbyNetworkTest {
    @Test fun home24GhzWpa2() {
        val n = toNearbyNetwork("MyHomeNet", 2437, "[WPA2-PSK-CCMP][ESS]", -48)!!
        assertTrue(n.is24GHz); assertTrue(n.wpa2); assertTrue(n.secured)
    }

    @Test fun fiveGhzIsNot24() {
        assertFalse(toNearbyNetwork("MyHomeNet-5G", 5180, "[WPA2-PSK-CCMP][ESS]", -50)!!.is24GHz)
    }

    @Test fun blankSsidIsNull() {
        assertNull(toNearbyNetwork("", 2412, "[ESS]", -50))
    }

    @Test fun openCameraAp() {
        val n = toNearbyNetwork("ZIOTA_880012345678", 2462, "[ESS]", -40)!!
        assertFalse(n.secured); assertEquals(CameraFamily.ZIOT, n.family)
    }

    @Test fun saeOnlyIsNotWpa2() {
        val n = toNearbyNetwork("x", 2412, "[SAE-CCMP][ESS]", -50)!!
        assertTrue(n.secured); assertFalse(n.wpa2)
    }
}
