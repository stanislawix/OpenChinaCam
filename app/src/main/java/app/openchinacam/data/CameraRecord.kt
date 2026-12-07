package app.openchinacam.data

import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import kotlinx.serialization.Serializable

/** Deliberately has no Wi-Fi password field: it must never be persisted. */
@Serializable
data class CameraRecord(
    val uid: String,
    val name: String,
    val family: CameraFamily,
    val shape: CameraShape,
    val ssid: String,
    val server: String,
    val configuredAtEpochMs: Long,
    val apName: String,
)
