package app.openchinacam.platform

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import javax.net.SocketFactory

/** Platform seam so release-on-every-exit can be unit tested without driving real network callbacks. */
internal interface NetworkRequester {
    /** Starts the request; the returned handle releases it (idempotent). */
    fun request(
        apSsid: String,
        onAvailable: (SocketFactory) -> Unit,
        onGateway: (String) -> Unit,
        onUnavailable: () -> Unit,
    ): AutoCloseable

    /** The camera AP network while the request is held, else null. */
    val heldNetwork: Network? get() = null
}

internal class AndroidNetworkRequester(private val connectivity: ConnectivityManager) : NetworkRequester {
    @Volatile override var heldNetwork: Network? = null
        private set

    override fun request(
        apSsid: String,
        onAvailable: (SocketFactory) -> Unit,
        onGateway: (String) -> Unit,
        onUnavailable: () -> Unit,
    ): AutoCloseable {
        val spec = WifiNetworkSpecifier.Builder().setSsid(apSsid).build()
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(spec)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                heldNetwork = network
                onAvailable(network.socketFactory)
                connectivity.getLinkProperties(network)?.let { gateway(it)?.let(onGateway) }
            }
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                gateway(lp)?.let(onGateway)
            }
            override fun onUnavailable() = onUnavailable()
        }
        try {
            connectivity.requestNetwork(req, cb)
        } catch (e: RuntimeException) { // SecurityException, TooManyRequestsException
            runCatching { connectivity.unregisterNetworkCallback(cb) }
            throw e
        }
        return AutoCloseable { heldNetwork = null; runCatching { connectivity.unregisterNetworkCallback(cb) } }
    }

    private fun gateway(lp: LinkProperties): String? =
        lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
}

/** Seam for the setup flow's tests. */
interface CameraNetwork {
    /** Joins the camera AP, runs [block] on its socket factory, always releases the request. Null if not joined in time. */
    suspend fun <T> withCameraNetwork(
        apSsid: String,
        timeoutMs: Long = 30_000,
        block: suspend (socketFactory: SocketFactory, cameraHost: String) -> T,
    ): T?
}

class CameraApConnector internal constructor(private val requester: NetworkRequester) : CameraNetwork {
    constructor(connectivity: ConnectivityManager) : this(AndroidNetworkRequester(connectivity))

    /** The camera AP network while [withCameraNetwork] holds its request; the phone's LAN address must never come from it. */
    val heldNetwork: Network? get() = requester.heldNetwork

    override suspend fun <T> withCameraNetwork(
        apSsid: String,
        timeoutMs: Long,
        block: suspend (socketFactory: SocketFactory, cameraHost: String) -> T,
    ): T? {
        val available = CompletableDeferred<SocketFactory?>()
        val gateway = CompletableDeferred<String>()
        val handle = try {
            requester.request(apSsid, { available.complete(it) }, { if (!java.net.InetAddress.getByName(it).isAnyLocalAddress) gateway.complete(it) }, { available.complete(null) })
        } catch (e: Exception) { // SecurityException, too many requests: same outcome as a declined prompt
            return null
        }
        try {
            val sf = withTimeoutOrNull(timeoutMs) { available.await() } ?: return null
            val host = withTimeoutOrNull(GATEWAY_WAIT_MS) { gateway.await() } ?: DEFAULT_HOST
            return block(sf, host)
        } finally {
            handle.close()
        }
    }

    private companion object {
        const val GATEWAY_WAIT_MS = 3_000L
        const val DEFAULT_HOST = "192.168.1.1"
    }
}
