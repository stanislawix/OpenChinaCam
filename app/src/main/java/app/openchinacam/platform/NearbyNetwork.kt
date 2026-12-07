package app.openchinacam.platform

import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.detectFamily

enum class Security { WPA2, WPA2_WPA3, WPA3_ONLY, ENTERPRISE, OPEN, OTHER }

data class NearbyNetwork(
    val ssid: String,
    val frequencyMhz: Int,
    val secured: Boolean,
    val security: Security,
    val levelDbm: Int,
) {
    val is24GHz: Boolean get() = frequencyMhz in 2400..2500
    val family: CameraFamily? get() = detectFamily(ssid)
}

fun toNearbyNetwork(ssid: String, frequencyMhz: Int, capabilities: String, levelDbm: Int): NearbyNetwork? {
    if (ssid.isBlank()) return null
    val secured = listOf("WPA", "WEP", "RSN", "SAE", "PSK", "EAP").any { capabilities.contains(it) }
    val psk = (capabilities.contains("WPA2") || capabilities.contains("RSN")) && capabilities.contains("PSK")
    val sae = capabilities.contains("SAE")
    val security = when {
        !secured -> Security.OPEN
        capabilities.contains("EAP") -> Security.ENTERPRISE
        psk && sae -> Security.WPA2_WPA3
        sae -> Security.WPA3_ONLY
        psk -> Security.WPA2
        else -> Security.OTHER
    }
    return NearbyNetwork(ssid, frequencyMhz, secured, security, levelDbm)
}
