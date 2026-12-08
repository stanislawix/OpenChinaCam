package app.openchinacam.platform

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

fun pickLanIpv4(addrs: List<InetAddress>): String? =
    addrs.firstOrNull { it is Inet4Address && it.isSiteLocalAddress && !it.isLoopbackAddress }?.hostAddress

/** A network as seen by [pickWifiIpv4]; [id] is compared with the excluded one. */
class NetCandidate<N>(val id: N, val wifi: Boolean, val addrs: List<InetAddress>)

/** First Wi-Fi candidate (caller orders the active network first) with a LAN IPv4, never the [exclude]d network (the camera AP we hold). */
fun <N> pickWifiIpv4(candidates: List<NetCandidate<N>>, exclude: N?): String? =
    candidates.firstNotNullOfOrNull { c -> if (c.wifi && c.id != exclude) pickLanIpv4(c.addrs) else null }

/** The phone's address on a home Wi-Fi, even when the active network is cellular (a Wi-Fi without internet). */
@Suppress("DEPRECATION") // allNetworks: a TRANSPORT_WIFI callback would be async for a one-shot read
fun phoneWifiIpv4(cm: ConnectivityManager, exclude: Network? = null): String? {
    val active = cm.activeNetwork
    val nets = listOfNotNull(active) + cm.allNetworks.filter { it != active }
    return pickWifiIpv4(
        nets.map { n ->
            NetCandidate(
                n, cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                cm.getLinkProperties(n)?.linkAddresses?.map { it.address } ?: emptyList(),
            )
        },
        exclude,
    )
}
