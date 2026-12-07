package app.openchinacam.platform

import app.openchinacam.driver.CameraFamily
import org.junit.Assert.*
import org.junit.Test

class NearbyNetworkTest {
    @Test fun home24GhzWpa2() {
        val n = toNearbyNetwork("MyHomeNet", 2437, "[WPA2-PSK-CCMP][ESS]", -48)!!
        assertTrue(n.is24GHz); assertEquals(Security.WPA2, n.security); assertTrue(n.secured)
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
        assertTrue(n.secured); assertEquals(Security.WPA3_ONLY, n.security)
    }

    @Test fun wpa3Only() = assertEquals(Security.WPA3_ONLY, toNearbyNetwork("x", 2412, "[RSN-SAE-CCMP][ESS]", -50)!!.security)

    @Test fun transition() = assertEquals(Security.WPA2_WPA3, toNearbyNetwork("x", 2412, "[RSN-PSK+SAE-CCMP][ESS]", -50)!!.security)

    @Test fun rsnPskIsWpa2() = assertEquals(Security.WPA2, toNearbyNetwork("x", 2412, "[RSN-PSK-CCMP][ESS]", -50)!!.security)

    @Test fun enterprise() = assertEquals(Security.ENTERPRISE, toNearbyNetwork("x", 2412, "[WPA2-EAP-CCMP][ESS]", -50)!!.security)

    @Test fun open() = assertEquals(Security.OPEN, toNearbyNetwork("x", 2412, "[ESS]", -50)!!.security)
}
