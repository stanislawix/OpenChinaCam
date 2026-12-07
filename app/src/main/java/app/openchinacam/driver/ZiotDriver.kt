package app.openchinacam.driver

import app.openchinacam.protocol.ziot.ZiotProtocolException
import app.openchinacam.protocol.ziot.ZiotSetupFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import javax.net.SocketFactory

/** Z-IOT and its clones: one TCP exchange on [port] of the camera's gateway. */
class ZiotDriver(
    private val port: Int = 8266,
    private val timeoutMs: Int = 5000,
    private val probeTimeoutMs: Int = 3000,
) : CameraDriver {
    override val family = CameraFamily.ZIOT

    override suspend fun probe(socketFactory: SocketFactory, cameraHost: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                socketFactory.createSocket().use { s ->
                    guarded(s) { s.connect(InetSocketAddress(cameraHost, port), probeTimeoutMs) }
                }
                true
            } catch (e: IOException) {
                false
            }
        }

    override suspend fun configure(socketFactory: SocketFactory, cameraHost: String, request: SetupRequest): SetupResult =
        withContext(Dispatchers.IO) {
            val frame = try {
                ZiotSetupFrame.encode(request.ssid, request.password, request.server.toString(), request.tzMinutes)
            } catch (e: IllegalArgumentException) {
                return@withContext SetupResult.Failure(FailureReason.INVALID_REQUEST)
            }
            val s = try {
                socketFactory.createSocket()
            } catch (e: IOException) {
                return@withContext SetupResult.Failure(FailureReason.NO_CONNECTION)
            }
            s.use {
                guarded(s) {
                    try {
                        try { s.connect(InetSocketAddress(cameraHost, port), timeoutMs) } catch (e: IOException) {
                            return@guarded SetupResult.Failure(FailureReason.NO_CONNECTION)
                        }
                        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
                        s.getOutputStream().apply { write(frame); flush() }
                        SetupResult.Accepted(ZiotSetupFrame.decodeUid(readFrame(s, deadline)))
                    } catch (e: ZiotProtocolException) {
                        SetupResult.Failure(FailureReason.BAD_REPLY)
                    } catch (e: IOException) { // timeout, EOF, reset: all "no reply"
                        SetupResult.Failure(FailureReason.NO_REPLY)
                    }
                }
            }
        }

    /** Blocking socket calls ignore coroutine cancellation: closing the socket from a watcher unblocks them at once. */
    private fun <T> CoroutineScope.guarded(s: java.net.Socket, block: () -> T): T {
        val watcher = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { runCatching { s.close() } } }
        try { return block() } finally { watcher.cancel() }
    }

    /** Reads until the header's length says the frame is complete, within one overall deadline; garbage magic returns early so decode rejects it. */
    private fun readFrame(s: java.net.Socket, deadline: Long): ByteArray {
        val input = s.getInputStream()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        var total = Int.MAX_VALUE
        while (out.size() < total) {
            val left = (deadline - System.nanoTime()) / 1_000_000L
            if (left <= 0) throw SocketTimeoutException("deadline")
            s.soTimeout = left.toInt()
            val n = input.read(buf)
            if (n < 0) throw EOFException()
            out.write(buf, 0, n)
            val b = out.toByteArray()
            if (b.size >= 2 && (b[0] != 0x86.toByte() || b[1] != 0x86.toByte())) return b
            if (b.size >= 8) total = 8 + (((b[6].toInt() and 0xFF) shl 8) or (b[7].toInt() and 0xFF)) + 2
        }
        return out.toByteArray()
    }
}
