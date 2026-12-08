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

    private fun net(id: Int, wifi: Boolean, vararg a: String) = NetCandidate(id, wifi, a.map(::ip))

    @Test fun excludedNetworkIsNeverReturned() {
        val nets = listOf(net(1, true, "192.168.1.23"), net(2, true, "10.0.0.5"))
        assertEquals("10.0.0.5", pickWifiIpv4(nets, exclude = 1))
        assertNull(pickWifiIpv4(nets.take(1), exclude = 1))
    }

    @Test fun lan192_168_1IsReturnedWhenNotExcluded() =
        assertEquals("192.168.1.23", pickWifiIpv4(listOf(net(1, true, "192.168.1.23")), exclude = 9))

    @Test fun cellularSkippedAndOrderKept() {
        val nets = listOf(net(1, false, "10.9.9.9"), net(2, true, "192.168.0.4"), net(3, true, "10.0.0.5"))
        assertEquals("192.168.0.4", pickWifiIpv4(nets, exclude = null))
    }
}
