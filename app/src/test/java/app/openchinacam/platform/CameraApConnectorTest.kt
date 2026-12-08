package app.openchinacam.platform

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import javax.net.SocketFactory

class CameraApConnectorTest {
    private class Fake(val onRequest: (avail: (SocketFactory) -> Unit, gw: (String) -> Unit, no: () -> Unit) -> Unit) : NetworkRequester {
        var released = 0
        override fun request(apSsid: String, onAvailable: (SocketFactory) -> Unit, onGateway: (String) -> Unit, onUnavailable: () -> Unit): AutoCloseable {
            onRequest(onAvailable, onGateway, onUnavailable)
            return AutoCloseable { released++ }
        }
    }

    private fun requester(onRequest: (avail: (SocketFactory) -> Unit, no: () -> Unit) -> Unit) =
        Fake { avail, gw, no -> onRequest(avail, no); gw("10.0.0.1") }

    private val ready = SocketFactory.getDefault()

    @Test fun gatewayArrivingLaterIsUsed() = runTest {
        val gwHolder = arrayOfNulls<(String) -> Unit>(1)
        val r = Fake { avail, gw, _ -> avail(ready); gwHolder[0] = gw }
        val job = async { CameraApConnector(r).withCameraNetwork("ap") { _, host -> host } }
        runCurrent(); gwHolder[0]!!("172.16.0.1")
        assertEquals("172.16.0.1", job.await())
    }

    @Test fun noGatewayFallsBack() = runTest {
        val r = Fake { avail, _, _ -> avail(ready) }
        assertEquals("192.168.1.1", CameraApConnector(r).withCameraNetwork("ap") { _, host -> host })
        assertEquals(1, r.released)
    }

    @Test fun anyLocalGatewayIsSkipped() = runTest {
        val r = Fake { avail, gw, _ -> avail(ready); gw("0.0.0.0") }
        assertEquals("192.168.1.1", CameraApConnector(r).withCameraNetwork("ap") { _, host -> host })
    }

    @Test fun throwingRequestReturnsNull() = runTest {
        val r = object : NetworkRequester {
            override fun request(apSsid: String, onAvailable: (SocketFactory) -> Unit, onGateway: (String) -> Unit, onUnavailable: () -> Unit): AutoCloseable =
                throw SecurityException("no")
        }
        assertNull(CameraApConnector(r).withCameraNetwork("ap") { _, _ -> 1 })
    }

    @Test fun releasedAfterBlockReturns() = runTest {
        val r = requester { ok, _ -> ok(ready) }
        val out = CameraApConnector(r).withCameraNetwork("ap") { _, host -> host }
        assertEquals("10.0.0.1", out); assertEquals(1, r.released)
    }

    @Test fun releasedWhenBlockThrows() = runTest {
        val r = requester { ok, _ -> ok(ready) }
        try { CameraApConnector(r).withCameraNetwork<Unit>("ap") { _, _ -> error("boom") }; fail() }
        catch (e: IllegalStateException) { }
        assertEquals(1, r.released)
    }

    @Test fun releasedOnTimeout() = runTest {
        val r = requester { _, _ -> }
        assertNull(CameraApConnector(r).withCameraNetwork("ap", timeoutMs = 1000) { _, _ -> 1 })
        assertEquals(1, r.released)
    }

    @Test fun releasedOnUnavailable() = runTest {
        val r = requester { _, no -> no() }
        assertNull(CameraApConnector(r).withCameraNetwork("ap") { _, _ -> 1 })
        assertEquals(1, r.released)
    }

    @Test fun releasedOnCancellation() = runTest {
        val r = requester { ok, _ -> ok(ready) }
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            CameraApConnector(r).withCameraNetwork("ap") { _, _ -> awaitCancellation() }
        }
        job.cancelAndJoin()
        assertEquals(1, r.released)
    }
}

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class WifiScannerTest {
    private val ctx = org.robolectric.RuntimeEnvironment.getApplication() as Context

    @Test fun noPermission() = runTest {
        assertEquals(ScanState.Problem(ScanProblem.NO_PERMISSION), WifiScanner(ctx).scan().first())
    }

    @Test fun wifiOff() = runTest {
        shadowOf(ctx as android.app.Application).grantPermissions(
            android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.NEARBY_WIFI_DEVICES)
        @Suppress("DEPRECATION") ctx.getSystemService(WifiManager::class.java).setWifiEnabled(false)
        assertEquals(ScanState.Problem(ScanProblem.WIFI_OFF), WifiScanner(ctx).scan().first())
    }

    @Suppress("DEPRECATION")
    private fun granted() {
        shadowOf(ctx as android.app.Application).grantPermissions(
            android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.NEARBY_WIFI_DEVICES)
    }

    private fun sr(ssid: String, level: Int) = android.net.wifi.ScanResult().apply {
        SSID = ssid; this.level = level; frequency = 2437; capabilities = "[ESS]"
    }

    private fun sr(ssid: String, level: Int, freq: Int, caps: String = "[WPA2-PSK-CCMP][ESS]") = android.net.wifi.ScanResult().apply {
        SSID = ssid; this.level = level; frequency = freq; capabilities = caps
    }

    @Test fun dualBandKeeps24GhzEntry() = runTest {
        granted()
        val shadow = shadowOf(ctx.getSystemService(WifiManager::class.java))
        shadow.setStartScanSucceeds(false)
        shadow.setScanResults(listOf(sr("Home", -40, 5180), sr("Home", -60, 2437), sr("Five", -50, 5180)))
        val nets = (WifiScanner(ctx).scan().take(2).toList()[1] as ScanState.Results).networks
        assertEquals(listOf("Five" to 5180, "Home" to 2437), nets.map { it.ssid to it.frequencyMhz })
    }

    @Test fun locationOff() = runTest {
        granted()
        shadowOf(ctx.getSystemService(android.location.LocationManager::class.java)).setLocationEnabled(false)
        assertEquals(ScanState.Problem(ScanProblem.LOCATION_OFF), WifiScanner(ctx).scan().first())
    }

    @Test fun rescansPeriodically() = runTest {
        granted()
        shadowOf(ctx.getSystemService(WifiManager::class.java)).setStartScanSucceeds(false)
        val got = mutableListOf<ScanState>()
        val job = launch { WifiScanner(ctx, rescanMs = 1_000).scan().collect { got += it } }
        advanceTimeBy(2_500); runCurrent()
        job.cancel()
        assertEquals(3, got.count { it == ScanState.Problem(ScanProblem.THROTTLED) })
    }

    @Test fun throttledStillEmitsCachedDeduplicatedStrongest() = runTest {
        granted()
        val shadow = shadowOf(ctx.getSystemService(WifiManager::class.java))
        shadow.setStartScanSucceeds(false)
        shadow.setScanResults(listOf(sr("A", -70), sr("A", -40), sr("B", -60)))
        val states = WifiScanner(ctx).scan().take(2).toList()
        assertEquals(ScanState.Problem(ScanProblem.THROTTLED), states[0])
        val nets = (states[1] as ScanState.Results).networks
        assertEquals(listOf("A" to -40, "B" to -60), nets.map { it.ssid to it.levelDbm })
    }
}

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CameraApHeldNetworkTest {
    private class Holding : NetworkRequester {
        override var heldNetwork: android.net.Network? = null
        override fun request(apSsid: String, onAvailable: (SocketFactory) -> Unit, onGateway: (String) -> Unit, onUnavailable: () -> Unit): AutoCloseable {
            heldNetwork = org.robolectric.shadows.ShadowNetwork.newInstance(7)
            onAvailable(SocketFactory.getDefault()); onGateway("192.168.1.1")
            return AutoCloseable { heldNetwork = null }
        }
    }

    @Test fun heldNetworkIsSetDuringBlockAndNullAfter() = runTest {
        val c = CameraApConnector(Holding())
        assertNull(c.heldNetwork)
        c.withCameraNetwork("ap") { _, _ -> assertNotNull(c.heldNetwork) }
        assertNull(c.heldNetwork)
    }
}
