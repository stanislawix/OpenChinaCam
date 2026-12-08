package app.openchinacam.platform

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

fun pickLanIpv4(addrs: List<InetAddress>): String? =
    addrs.firstOrNull { it is Inet4Address && it.isSiteLocalAddress && !it.isLoopbackAddress }?.hostAddress

/** The camera's own setup AP: the phone holds 192.168.1.x and the gateway is 192.168.1.1. It is not the user's LAN. */
fun isCameraAp(ip: String?, gateway: String?): Boolean = ip?.startsWith("192.168.1.") == true && gateway == "192.168.1.1"

/** The phone's address on a home Wi-Fi, even when the active network is cellular (a Wi-Fi without internet). */
@Suppress("DEPRECATION") // allNetworks: a TRANSPORT_WIFI callback would be async for a one-shot read
fun phoneWifiIpv4(cm: ConnectivityManager): String? {
    fun lan(net: android.net.Network): String? {
        if (cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return null
        val props: LinkProperties = cm.getLinkProperties(net) ?: return null
        val ip = pickLanIpv4(props.linkAddresses.map { it.address })
        val gw = props.routes.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress
        return ip.takeUnless { isCameraAp(it, gw) }
    }
    return cm.activeNetwork?.let(::lan) ?: cm.allNetworks.firstNotNullOfOrNull(::lan)
}
