package app.openchinacam.driver

enum class CameraShape { BULB, DOME, PTZ, BULLET, CUBE }

enum class CameraFamily(val displayName: String, val supported: Boolean, val defaultShape: CameraShape) {
    ZIOT("Z-IOT i klony", true, CameraShape.BULB),
    V380("V380", false, CameraShape.CUBE),
    ICSEE("iCSee", false, CameraShape.PTZ),
    YOOSEE("Yoosee", false, CameraShape.DOME),
    CAMHI("CamHi", false, CameraShape.PTZ),
}

// Case-sensitive, as the APs broadcast them. V380 needs a digit after "MV" so "MVNO-Home" does not match.
private val AP_PATTERNS = listOf(
    Regex("^ZIOTA_") to CameraFamily.ZIOT,
    Regex("^MV\\d") to CameraFamily.V380,
    Regex("^robot_") to CameraFamily.ICSEE,
    Regex("^beward_") to CameraFamily.ICSEE,
    Regex("^GW_AP_") to CameraFamily.YOOSEE,
    Regex("^IPCAM-") to CameraFamily.CAMHI,
)

fun detectFamily(ssid: String): CameraFamily? =
    AP_PATTERNS.firstOrNull { it.first.containsMatchIn(ssid) }?.second
