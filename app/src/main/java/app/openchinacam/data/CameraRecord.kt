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
    /** Microphone gain for talking through this camera (phone-side setting). */
    val talkGain: Int = DEFAULT_TALK_GAIN,
)

const val DEFAULT_TALK_GAIN = 6
/** Offered gains: off, small, medium, large. */
val TALK_GAINS = listOf(1, 3, 6, 10)
