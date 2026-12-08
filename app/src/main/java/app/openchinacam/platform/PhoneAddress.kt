package app.openchinacam.platform

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

fun pickLanIpv4(addrs: List<InetAddress>): String? =
    addrs.firstOrNull { it is Inet4Address && it.isSiteLocalAddress && !it.isLoopbackAddress }?.hostAddress

fun phoneWifiIpv4(cm: ConnectivityManager): String? {
    val net = cm.activeNetwork ?: return null
    if (cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return null
    val props = cm.getLinkProperties(net) ?: return null
    return pickLanIpv4(props.linkAddresses.map { it.address })
}
