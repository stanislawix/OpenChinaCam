package app.openchinacam.platform

import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.detectFamily

data class NearbyNetwork(
    val ssid: String,
    val frequencyMhz: Int,
    val secured: Boolean,
    val wpa2: Boolean,
    val levelDbm: Int,
) {
    val is24GHz: Boolean get() = frequencyMhz in 2400..2500
    val family: CameraFamily? get() = detectFamily(ssid)
}

fun toNearbyNetwork(ssid: String, frequencyMhz: Int, capabilities: String, levelDbm: Int): NearbyNetwork? {
    if (ssid.isBlank()) return null
    val secured = listOf("WPA", "WEP", "RSN", "SAE", "PSK", "EAP").any { capabilities.contains(it) }
    return NearbyNetwork(ssid, frequencyMhz, secured, capabilities.contains("WPA2") || (capabilities.contains("RSN") && capabilities.contains("PSK")), levelDbm)
}
