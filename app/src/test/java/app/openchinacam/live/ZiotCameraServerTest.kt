package app.openchinacam.live

import app.openchinacam.protocol.ziot.SignalFrame
import app.openchinacam.protocol.ziot.SignalParser
import app.openchinacam.protocol.ziot.Ziot
import app.openchinacam.protocol.ziot.encodeSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Random

class ZiotCameraServerTest {
    private val uid = "880012345678"
    private val job = Job()
    private val scope = CoroutineScope(job + Dispatchers.IO)
    private val events = Channel<LinkEvent>(Channel.UNLIMITED)
    private lateinit var server: ZiotCameraServer
    private val sockets = ArrayList<Socket>()

    /** A real client on loopback: sends frames, reads frames. */
    private inner class FakeCamera(port: Int, val camUid: String = uid, from: String? = null) {
        val sock = Socket().also {
            sockets += it; it.soTimeout = 4000
            if (from != null) it.bind(InetSocketAddress(InetAddress.getByName(from), 0))
            it.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
        }
        private val parser = SignalParser()
        private val pending = ArrayDeque<SignalFrame>()
        fun send(cmd: Int, data: ByteArray = ByteArray(0), seq: Int = 7) {
            sock.getOutputStream().write(encodeSignal(SignalFrame(cmd, seq, camUid, data))); sock.getOutputStream().flush()
        }
        fun next(): SignalFrame {
            val b = ByteArray(4096)
            while (pending.isEmpty()) {
                val n = sock.getInputStream().read(b)
                if (n < 0) throw java.io.EOFException()
                pending += parser.feed(b, n)
            }
            return pending.removeFirst()
        }
        fun isClosed(): Boolean = try { while (true) next(); false } catch (_: java.io.EOFException) { true } catch (_: SocketTimeoutException) { false } catch (_: java.io.IOException) { true }
    }

    @Before fun setUp() {
        server = ZiotCameraServer(uid, Ports(0, 0, 0), clock = { 1_700_000_000L }, startDelayMs = 50, controlDelayMs = 50, keepaliveMs = 60_000)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { server.events.collect { events.trySend(it) } }
        server.start(scope)
    }

    @After fun tearDown() { sockets.forEach { runCatching { it.close() } }; job.cancel(); runBlocking { server.stop() } }

    private fun ev(): LinkEvent = runBlocking { withTimeout(4000) { events.receive() } }
    private fun register(): FakeCamera =
        FakeCamera(server.boundPorts.signal).also { it.send(0x0001, ByteArray(0), 5); assertEquals(0x8000, it.next().cmd) }

    @Test(timeout = 5000) fun registerReplyAndEvent() {
        val c = FakeCamera(server.boundPorts.signal)
        c.send(0x0001, ByteArray(0), 5)
        val r = c.next()
        assertEquals(0x8000, r.cmd)
        assertEquals(5, ((r.data[0].toInt() and 0xFF) shl 8) or (r.data[1].toInt() and 0xFF))
        assertEquals("127.0.0.1", String(r.data, 2, 20).trimEnd('\u0000'))
        val rtp = ((r.data[24].toInt() and 0xFF) shl 8) or (r.data[25].toInt() and 0xFF)
        assertEquals(server.boundPorts.rtp, rtp)
        assertEquals(LinkEvent.Registered(uid), ev())
    }

    @Test(timeout = 5000) fun startSequence() {
        val c = register()
        val t = c.next(); assertEquals(0x8005, t.cmd); assertArrayEquals(Ziot.TOKEN.toByteArray(), t.data)
        val a = c.next(); assertEquals(0x8301, a.cmd); assertArrayEquals(Ziot.control(Ziot.OP_START), a.data)
        val b = c.next(); assertEquals(0x8301, b.cmd); assertArrayEquals(Ziot.control(Ziot.OP_QUALITY, "0"), b.data)
    }

    @Test(timeout = 5000) fun timeAckAndState() {
        val c = register(); ev()
        c.send(0x0021)
        var f = c.next()
        while (f.cmd != 0x8021) f = c.next()
        assertArrayEquals(Ziot.time(1_700_000_000L), f.data)
        c.send(0x0004, byteArrayOf(1, 0, 5, 0, 1), 9)
        while (f.cmd != 0x8001) f = c.next()
        assertArrayEquals(Ziot.ack(9, 0x0004), f.data)
        assertEquals(LinkEvent.State(mapOf(5 to 1)), ev())
    }

    @Test(timeout = 5000) fun rtpFrameIsEmitted() {
        register(); ev()
        val jpeg = ByteArray(3000) { (it * 7).toByte() }.also { it[0] = 0xFF.toByte(); it[1] = 0xD8.toByte() }
        fun frag(off: Int, d: ByteArray, marker: Boolean): ByteArray {
            val h = ByteArray(12).also { it[0] = 0x80.toByte(); it[1] = (26 or if (marker) 0x80 else 0).toByte(); it[7] = 1 }
            return h + byteArrayOf(0, (off shr 16).toByte(), (off shr 8).toByte(), off.toByte(), 1, 80, 80, 60) + d
        }
        DatagramSocket().use { u ->
            for ((o, e) in listOf(0 to 1400, 1400 to 2800, 2800 to 3000))
                u.send(frag(o, jpeg.copyOfRange(o, e), e == 3000).let { DatagramPacket(it, it.size, InetAddress.getByName("127.0.0.1"), server.boundPorts.rtp) })
        }
        assertArrayEquals(jpeg, (ev() as LinkEvent.Frame).jpeg)
    }

    @Test(timeout = 5000) fun controlReachesCamera() {
        val c = register()
        server.control(Ziot.OP_LIGHT, "1")
        var f = c.next()
        while (!(f.cmd == 0x8301 && f.data[0].toInt() == Ziot.OP_LIGHT)) f = c.next()
        assertArrayEquals(byteArrayOf(0x15, 0, 1, 0x31), f.data)
    }

    @Test(timeout = 5000) fun talkGoesToMediaSession() {
        server.talk(ByteArray(320)) // no-op without a session
        register()
        val m = FakeCamera(server.boundPorts.media)
        m.send(0x0001) // camera announces itself on 8885 too
        assertEquals(0x8001, m.next().cmd)
        server.talk(ByteArray(320) { 1 })
        val f = m.next()
        assertEquals(0x8500, f.cmd); assertEquals(333, f.data.size); assertEquals(8, f.data[0].toInt())
    }

    @Test(timeout = 5000) fun reconnectReplacesOldSocket() {
        val first = register(); ev()
        val second = register()
        assertTrue(first.isClosed())
        assertEquals(LinkEvent.Registered(uid), ev())
        server.control(Ziot.OP_LIGHT, "1")
        var f = second.next()
        while (f.cmd != 0x8301 || f.data[0].toInt() != Ziot.OP_LIGHT) f = second.next()
        assertNull(events.tryReceive().getOrNull()) // replaced socket closing is not a Disconnected
    }

    @Test(timeout = 5000) fun stopSendsStopAndFreesPorts() {
        val c = register()
        val ports = server.boundPorts
        runBlocking { server.stop() }
        var f = c.next()
        while (!(f.cmd == 0x8301 && f.data[0].toInt() == Ziot.OP_STOP)) f = c.next()
        assertTrue(c.isClosed())
        val again = ZiotCameraServer(uid, ports); again.start(scope)
        runBlocking { again.stop() }
    }

    @Test(timeout = 8000) fun stateSurvivesFrameFlood() {
        val s2 = ZiotCameraServer(uid, Ports(0, 0, 0), startDelayMs = 60_000)
        val got = java.util.concurrent.CopyOnWriteArrayList<LinkEvent>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { s2.events.collect { gate.await(); got += it } }
        s2.start(scope)
        val c = FakeCamera(s2.boundPorts.signal)
        c.send(0x0001); c.next()
        DatagramSocket().use { u ->
            for (i in 1..100) {
                val h = ByteArray(12).also { it[0] = 0x80.toByte(); it[1] = (26 or 0x80).toByte(); it[7] = i.toByte() }
                val pkt = h + byteArrayOf(0, 0, 0, 0, 1, 80, 80, 60, 0xFF.toByte(), 0xD8.toByte(), 1, 2)
                u.send(DatagramPacket(pkt, pkt.size, InetAddress.getByName("127.0.0.1"), s2.boundPorts.rtp))
            }
        }
        Thread.sleep(500)
        c.send(0x0004, byteArrayOf(1, 0, 5, 0, 1), 9)
        Thread.sleep(200)
        gate.complete(Unit)
        while (got.none { it is LinkEvent.State }) Thread.sleep(20)
        assertEquals(LinkEvent.State(mapOf(5 to 1)), got.last { it is LinkEvent.State })
        runBlocking { s2.stop() }
    }

    @Test(timeout = 5000) fun restartAfterStop() {
        val c1 = register(); ev()
        runBlocking { server.stop() }
        assertTrue(c1.isClosed())
        server.start(scope)
        val c2 = register()
        assertEquals(LinkEvent.Registered(uid), ev())
        server.control(Ziot.OP_LIGHT, "1")
        var f = c2.next()
        while (f.cmd != 0x8301 || f.data[0].toInt() != Ziot.OP_LIGHT) f = c2.next()
    }

    @Test(timeout = 5000) fun stopClosesOtherUidSessions() {
        val other = FakeCamera(server.boundPorts.signal, "111111111111")
        other.send(0x0001); other.next()
        val idle = FakeCamera(server.boundPorts.signal) // never sends anything
        runBlocking { server.stop() }
        assertTrue(other.isClosed())
        assertTrue(idle.isClosed())
    }

    @Test(timeout = 5000) fun garbageIsIgnored() {
        Socket(InetAddress.getByName("127.0.0.1"), server.boundPorts.signal).use { it.getOutputStream().write(ByteArray(10240).also { b -> Random(1).nextBytes(b) }) }
        Thread.sleep(200)
        assertNull(events.tryReceive().getOrNull())
        register() // still serving
    }

    @Test(timeout = 5000) fun otherUidGetsNoStreamAndNoEvent() {
        val c = FakeCamera(server.boundPorts.signal, "111111111111")
        c.send(0x0001); assertEquals(0x8000, c.next().cmd)
        Thread.sleep(300) // would have been start sequence
        c.sock.soTimeout = 100
        try { c.next(); throw AssertionError("unexpected frame") } catch (_: SocketTimeoutException) {}
        assertNull(events.tryReceive().getOrNull())
    }

    @Test(timeout = 5000) fun mediaSessionFromOtherIpGetsNoTalk() {
        register() // the camera is 127.0.0.1
        val spoof = FakeCamera(server.boundPorts.media, from = "127.0.0.2")
        spoof.send(0x0001)
        assertEquals(0x8001, spoof.next().cmd) // acked like a foreign UID
        server.talk(ByteArray(320) { 1 })
        spoof.sock.soTimeout = 200
        try { spoof.next(); throw AssertionError("spoofed media session got talk") } catch (_: SocketTimeoutException) {}
    }

    @Test(timeout = 20000) fun clientThatNeverReadsGetsClosed() {
        val sock = Socket().also {
            sockets += it; it.receiveBufferSize = 1024
            it.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), server.boundPorts.signal))
        }
        val frame = encodeSignal(SignalFrame(0x0099, 1, "111111111111", ByteArray(0)))
        val batch = ByteArray(frame.size * 1000).also { for (i in 0 until 1000) frame.copyInto(it, i * frame.size) }
        var closed = false
        try { repeat(20_000) { sock.getOutputStream().write(batch) } } catch (_: java.io.IOException) { closed = true }
        assertTrue("session should be closed once its ack queue overflows", closed)
        register() // server still serves
    }

    @Test(timeout = 5000) fun fifthConnectionIsClosed() {
        repeat(4) { FakeCamera(server.boundPorts.signal) }
        assertTrue(FakeCamera(server.boundPorts.signal).isClosed())
        FakeCamera(server.boundPorts.media).send(0x0001) // the cap is per port
    }

    @Test(timeout = 5000) fun silentMediaSessionSurvivesTimeout() {
        val s2 = ZiotCameraServer(uid, Ports(0, 0, 0), startDelayMs = 60_000, sessionTimeoutMs = 150)
        s2.start(scope)
        val sig = FakeCamera(s2.boundPorts.signal)
        sig.send(0x0001); assertEquals(0x8000, sig.next().cmd)
        val m = FakeCamera(s2.boundPorts.media)
        m.send(0x0001); assertEquals(0x8001, m.next().cmd)
        Thread.sleep(600) // several timeouts with no traffic from the camera on 8885
        s2.talk(ByteArray(320) { 1 })
        assertEquals(0x8500, m.next().cmd)
        runBlocking { s2.stop() }
    }

    @Test(timeout = 5000) fun idleSessionTimesOut() {
        val s2 = ZiotCameraServer(uid, Ports(0, 0, 0), sessionTimeoutMs = 200)
        s2.start(scope)
        assertTrue(FakeCamera(s2.boundPorts.signal).isClosed())
        runBlocking { s2.stop() }
    }
}
