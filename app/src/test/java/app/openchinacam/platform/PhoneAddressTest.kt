package app.openchinacam.platform

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneAddressTest {
    private fun ip(s: String) = InetAddress.getByName(s)

    @Test fun picksFirstSiteLocalIpv4() = assertEquals(
        "10.42.0.57",
        pickLanIpv4(listOf(ip("fe80::1"), ip("127.0.0.1"), ip("10.42.0.57"), ip("192.168.0.23"))),
    )

    @Test fun emptyIsNull() = assertNull(pickLanIpv4(emptyList()))

    @Test fun publicIsNull() = assertNull(pickLanIpv4(listOf(ip("8.8.8.8"))))
}
