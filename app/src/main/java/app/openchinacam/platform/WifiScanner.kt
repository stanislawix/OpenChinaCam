package app.openchinacam.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class ScanProblem { NO_PERMISSION, WIFI_OFF, THROTTLED }

sealed interface ScanState {
    data class Results(val networks: List<NearbyNetwork>) : ScanState
    data class Problem(val problem: ScanProblem) : ScanState
}

class WifiScanner(private val context: Context) {
    private fun granted(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun scan(): Flow<ScanState> = callbackFlow {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val permitted = granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
            (Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.NEARBY_WIFI_DEVICES))
        when {
            !permitted -> { trySend(ScanState.Problem(ScanProblem.NO_PERMISSION)); close(); return@callbackFlow }
            !wifi.isWifiEnabled -> { trySend(ScanState.Problem(ScanProblem.WIFI_OFF)); close(); return@callbackFlow }
        }
        fun results() = ScanState.Results(
            wifi.scanResults
                .mapNotNull { toNearbyNetwork(it.SSID.orEmpty(), it.frequency, it.capabilities.orEmpty(), it.level) }
                .groupBy { it.ssid }.values.map { g -> g.maxBy { it.levelDbm } }
                .sortedByDescending { it.levelDbm },
        )
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { trySend(results()) }
        }
        context.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        // startScan is deprecated and throttled (4/2min foreground); false means throttled, cached results still help.
        @Suppress("DEPRECATION")
        if (!wifi.startScan()) {
            trySend(ScanState.Problem(ScanProblem.THROTTLED))
            trySend(results())
        }
        awaitClose { context.unregisterReceiver(receiver) }
    }
}
