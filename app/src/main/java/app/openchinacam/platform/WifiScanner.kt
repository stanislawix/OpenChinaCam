package app.openchinacam.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.location.LocationManager
import android.os.Build
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class ScanProblem { NO_PERMISSION, WIFI_OFF, THROTTLED, LOCATION_OFF }

sealed interface ScanState {
    data class Results(val networks: List<NearbyNetwork>) : ScanState
    data class Problem(val problem: ScanProblem) : ScanState
}

class WifiScanner(private val context: Context, private val rescanMs: Long = 35_000) {
    private fun granted(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun scan(): Flow<ScanState> = callbackFlow {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val permitted = granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
            (Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.NEARBY_WIFI_DEVICES))
        when {
            !permitted -> { trySend(ScanState.Problem(ScanProblem.NO_PERMISSION)); close(); return@callbackFlow }
            !wifi.isWifiEnabled -> { trySend(ScanState.Problem(ScanProblem.WIFI_OFF)); close(); return@callbackFlow }
            !LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)) ->
                { trySend(ScanState.Problem(ScanProblem.LOCATION_OFF)); close(); return@callbackFlow }
        }
        fun results() = ScanState.Results(
            wifi.scanResults
                .mapNotNull { toNearbyNetwork(it.SSID.orEmpty(), it.frequency, it.capabilities.orEmpty(), it.level) }
                // Band steering: the strongest entry is often 5 GHz, but the camera needs the 2.4 GHz one.
                .groupBy { it.ssid }.values.map { g -> g.filter { it.is24GHz }.maxByOrNull { it.levelDbm } ?: g.maxBy { it.levelDbm } }
                .sortedByDescending { it.levelDbm },
        )
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { runCatching { results() }.fold(
                    { trySend(it) },
                    { if (it is SecurityException) trySend(ScanState.Problem(ScanProblem.NO_PERMISSION)) else throw it },
                )
            }
        }
        context.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        // startScan is deprecated and throttled (4/2min foreground); 35 s spacing stays under it. False means throttled, cached results still help.
        @Suppress("DEPRECATION")
        launch {
            while (true) {
                if (!wifi.startScan()) {
                    trySend(ScanState.Problem(ScanProblem.THROTTLED))
                    runCatching { results() }.onSuccess { trySend(it) }
                }
                delay(rescanMs)
            }
        }
        awaitClose { context.unregisterReceiver(receiver) }
    }
}
