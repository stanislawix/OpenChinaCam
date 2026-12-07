package app.openchinacam.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanPermissionsTest {
    private val loc = listOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION")

    @Test fun api31AsksFineAndCoarse() = assertEquals(loc, scanPermissions(31))
    @Test fun api33AddsNearbyWifi() = assertEquals(loc + "android.permission.NEARBY_WIFI_DEVICES", scanPermissions(33))
}
