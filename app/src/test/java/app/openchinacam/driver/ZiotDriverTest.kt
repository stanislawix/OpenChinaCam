package app.openchinacam.driver

import app.openchinacam.protocol.ziot.ZiotSetupFrame
import app.openchinacam.setup.ServerAddress
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import javax.net.SocketFactory
import kotlin.concurrent.thread

class ZiotDriverTest {
    private val reply = "86860015000000108001000c383830303132333435363738800d".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val request = SetupRequest("OCC-lab", "haslo1234", ServerAddress("192.168.0.50", 8882), 60)
    private val server = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
    private val sf = SocketFactory.getDefault()

    @After fun close() = server.close()

    private fun fake(block: (Socket) -> Unit) = thread(isDaemon = true) { server.accept().use(block) }
    private fun driver(port: Int = server.localPort) = ZiotDriver(port = port, timeoutMs = 500, probeTimeoutMs = 500)
    private fun configure(d: ZiotDriver = driver()) = runBlocking { d.configure(sf, "127.0.0.1", request) }

    @Test fun acceptedReturnsUid() {
        val expected = ZiotSetupFrame.encode("OCC-lab", "haslo1234", "192.168.0.50:8882", 60)
        var got: ByteArray? = null
        fake { s -> got = s.getInputStream().readNBytes(expected.size); s.getOutputStream().write(reply) }
        assertEquals(SetupResult.Accepted("880012345678"), configure())
        assertArrayEquals(expected, got)
    }

    @Test fun silentCameraTimesOut() {
        fake { Thread.sleep(2000) }
        val t = System.currentTimeMillis()
        assertEquals(SetupResult.Failure(FailureReason.NO_REPLY), configure())
        assertTrue(System.currentTimeMillis() - t < 2000)
    }

    @Test fun cancelUnblocksSilentCameraPromptly() = runBlocking {
        fake { Thread.sleep(4000) }
        val d = ZiotDriver(port = server.localPort, timeoutMs = 5000, probeTimeoutMs = 5000)
        val job = kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Default) { d.configure(sf, "127.0.0.1", request) }
        kotlinx.coroutines.delay(100)
        val t = System.currentTimeMillis()
        job.cancelAndJoin()
        assertTrue("cancel took ${System.currentTimeMillis() - t} ms", System.currentTimeMillis() - t < 300)
    }

    @Test fun refusedIsNoConnection() {
        val port = server.localPort; server.close()
        assertEquals(SetupResult.Failure(FailureReason.NO_CONNECTION), configure(driver(port)))
    }

    @Test fun garbageIsBadReply() {
        fake { s -> s.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n".toByteArray()) }
        assertEquals(SetupResult.Failure(FailureReason.BAD_REPLY), configure())
    }

    @Test fun replyInTwoChunks() {
        fake { s ->
            val o = s.getOutputStream()
            o.write(reply, 0, 10); o.flush(); Thread.sleep(100); o.write(reply, 10, reply.size - 10)
        }
        assertEquals(SetupResult.Accepted("880012345678"), configure())
    }

    @Test fun slowDripHitsOverallDeadline() {
        fake { s -> repeat(20) { s.getOutputStream().write(0x86); s.getOutputStream().flush(); Thread.sleep(200) } }
        val t = System.currentTimeMillis()
        assertEquals(SetupResult.Failure(FailureReason.NO_REPLY), configure())
        assertTrue(System.currentTimeMillis() - t < 1500)
    }

    @Test fun oversizedFieldIsInvalidRequest() {
        val r = runBlocking { driver().configure(sf, "127.0.0.1", request.copy(password = "x".repeat(300))) }
        assertEquals(SetupResult.Failure(FailureReason.INVALID_REQUEST), r)
    }

    @Test fun probeOpenPortIsTrue() {
        fake { }
        assertTrue(runBlocking { driver().probe(sf, "127.0.0.1") })
    }

    @Test fun probeClosedPortIsFalseQuickly() {
        val port = server.localPort; server.close()
        val t = System.currentTimeMillis()
        assertFalse(runBlocking { driver(port).probe(sf, "127.0.0.1") })
        assertTrue(System.currentTimeMillis() - t < 1000)
    }

    @Test fun familyIsZiot() = assertEquals(CameraFamily.ZIOT, driver().family)
}
