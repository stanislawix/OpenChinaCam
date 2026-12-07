package app.openchinacam.platform

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import javax.net.SocketFactory

class CameraApConnectorTest {
    private fun requester(onRequest: (onReady: (Ready) -> Unit, onUnavailable: () -> Unit) -> Unit) =
        object : NetworkRequester {
            var released = 0
            override fun request(apSsid: String, onReady: (Ready) -> Unit, onUnavailable: () -> Unit): AutoCloseable {
                onRequest(onReady, onUnavailable)
                return AutoCloseable { released++ }
            }
        }

    private val ready = Ready(SocketFactory.getDefault(), "10.0.0.1")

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
}
