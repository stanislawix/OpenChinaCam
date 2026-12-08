package app.openchinacam.platform

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAddressTest {
    private fun ip(s: String) = InetAddress.getByName(s)

    @Test fun picksFirstSiteLocalIpv4() = assertEquals(
        "10.42.0.57",
        pickLanIpv4(listOf(ip("fe80::1"), ip("127.0.0.1"), ip("10.42.0.57"), ip("192.168.0.23"))),
    )

    @Test fun emptyIsNull() = assertNull(pickLanIpv4(emptyList()))

    @Test fun publicIsNull() = assertNull(pickLanIpv4(listOf(ip("8.8.8.8"))))

    @Test fun cameraApIsExcluded() {
        assertTrue(isCameraAp("192.168.1.23", "192.168.1.1"))
        assertFalse(isCameraAp("192.168.1.23", "192.168.1.254")) // a home router that happens to use 192.168.1.x
        assertFalse(isCameraAp("192.168.0.23", "192.168.0.1"))
        assertFalse(isCameraAp("10.0.0.5", null))
    }
}
