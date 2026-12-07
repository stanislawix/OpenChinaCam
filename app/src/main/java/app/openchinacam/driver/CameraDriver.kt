package app.openchinacam.driver

import app.openchinacam.setup.ServerAddress
import javax.net.SocketFactory

data class SetupRequest(val ssid: String, val password: String, val server: ServerAddress, val tzMinutes: Int) {
    override fun toString() = "SetupRequest(ssid=$ssid, password=•••, server=$server, tzMinutes=$tzMinutes)"
}

sealed interface SetupResult {
    data class Accepted(val uid: String) : SetupResult
    data class Failure(val reason: FailureReason) : SetupResult
}

enum class FailureReason { NO_CONNECTION, NO_REPLY, BAD_REPLY, INVALID_REQUEST }

interface CameraDriver {
    val family: CameraFamily
    /** True if the camera port accepts a TCP connection; never throws. */
    suspend fun probe(socketFactory: SocketFactory, cameraHost: String): Boolean
    suspend fun configure(socketFactory: SocketFactory, cameraHost: String, request: SetupRequest): SetupResult
}

fun driverFor(family: CameraFamily): CameraDriver? = when (family) {
    CameraFamily.ZIOT -> ZiotDriver()
    else -> null
}
