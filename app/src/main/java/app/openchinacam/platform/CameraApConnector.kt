package app.openchinacam.platform

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import javax.net.SocketFactory

internal class Ready(val socketFactory: SocketFactory, val host: String)

/** Platform seam so release-on-every-exit can be unit tested without driving real network callbacks. */
internal interface NetworkRequester {
    /** Starts the request; the returned handle releases it (idempotent). */
    fun request(apSsid: String, onReady: (Ready) -> Unit, onUnavailable: () -> Unit): AutoCloseable
}

internal class AndroidNetworkRequester(private val connectivity: ConnectivityManager) : NetworkRequester {
    override fun request(apSsid: String, onReady: (Ready) -> Unit, onUnavailable: () -> Unit): AutoCloseable {
        val spec = WifiNetworkSpecifier.Builder().setSsid(apSsid).build()
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(spec)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onReady(Ready(network.socketFactory, gateway(network)))
            override fun onUnavailable() = onUnavailable()
        }
        connectivity.requestNetwork(req, cb)
        return AutoCloseable { runCatching { connectivity.unregisterNetworkCallback(cb) } }
    }

    // shortcut: link properties may not be populated yet at onAvailable; then we fall back to 192.168.1.1.
    private fun gateway(network: Network): String =
        connectivity.getLinkProperties(network)?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
            ?: "192.168.1.1"
}

class CameraApConnector internal constructor(private val requester: NetworkRequester) {
    constructor(connectivity: ConnectivityManager) : this(AndroidNetworkRequester(connectivity))

    /** Joins the camera AP, runs [block] on its socket factory, always releases the request. Null if not joined in time. */
    suspend fun <T> withCameraNetwork(
        apSsid: String,
        timeoutMs: Long = 30_000,
        block: suspend (socketFactory: SocketFactory, cameraHost: String) -> T,
    ): T? {
        val ready = CompletableDeferred<Ready?>()
        val handle = requester.request(apSsid, { ready.complete(it) }, { ready.complete(null) })
        try {
            val net = withTimeoutOrNull(timeoutMs) { ready.await() } ?: return null
            return block(net.socketFactory, net.host)
        } finally {
            handle.close()
        }
    }
}
