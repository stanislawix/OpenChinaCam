package app.openchinacam.ui.setup

import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.driver.SetupResult
import app.openchinacam.platform.NearbyNetwork
import app.openchinacam.platform.ScanState
import app.openchinacam.platform.Security
import app.openchinacam.setup.InputError
import app.openchinacam.setup.Parsed
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import app.openchinacam.setup.parseServer

enum class Step { FIND, NETWORK, SERVER, SEND, DONE }

enum class ServerChoice { PHONE, MINE, OTHER, VENDOR }

/** A camera AP the user may pick: known supported family, or any open 2.4 GHz AP we will probe. */
val NearbyNetwork.cameraSelectable: Boolean get() = family?.supported ?: true

/** The home network must be 2.4 GHz and WPA2: that is all the camera can join. */
val NearbyNetwork.targetSelectable: Boolean get() = is24GHz && (security == Security.WPA2 || security == Security.WPA2_WPA3)

data class SetupState(
    val step: Step = Step.FIND,
    val scan: ScanState? = null,
    val throttled: Boolean = false,
    val selectedAp: NearbyNetwork? = null,
    val selectedTarget: NearbyNetwork? = null,
    val password: String = "",
    val serverChoice: ServerChoice = ServerChoice.OTHER,
    val otherServerText: String = "",
    val defaultServer: ServerAddress? = null,
    /** The phone's Wi-Fi address, read on reaching the server step (before the camera AP is joined). */
    val phoneIp: String? = null,
    val inputError: InputError? = null,
    val sending: Boolean = false,
    val result: SetupResult? = null,
    /** The unknown AP did not answer like a Z-IOT camera (a state-level reason, not a driver one). */
    val notACamera: Boolean = false,
    val family: CameraFamily = CameraFamily.ZIOT,
    val name: String = "",
    val shape: CameraShape = CameraShape.BULB,
    val saved: Boolean = false,
    val saveFailed: Boolean = false,
) {
    override fun toString() = "SetupState(step=$step, selectedAp=${selectedAp?.ssid}, selectedTarget=${selectedTarget?.ssid}, password=•••, serverChoice=$serverChoice)"

    private val networks get() = (scan as? ScanState.Results)?.networks.orEmpty()

    /** Camera APs: recognised families (supported or not) and any other open 2.4 GHz AP. */
    val aps: List<NearbyNetwork> get() = networks.filter { it.family != null || (!it.secured && it.is24GHz) }

    /** Home-network candidates: secured, not a camera AP. */
    val targets: List<NearbyNetwork> get() = networks.filter { it.secured && it.family == null }

    val server: ServerAddress? get() = when (serverChoice) {
        ServerChoice.PHONE -> phoneIp?.let { ServerAddress(it, 8882) }
        ServerChoice.MINE -> defaultServer
        ServerChoice.OTHER -> (parseServer(otherServerText) as? Parsed.Ok)?.value
        ServerChoice.VENDOR -> VENDOR_SERVER
    }
}
