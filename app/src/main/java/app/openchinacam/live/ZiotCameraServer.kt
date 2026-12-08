package app.openchinacam.live

import app.openchinacam.protocol.ziot.RtpAssembler
import app.openchinacam.protocol.ziot.RtpOut
import app.openchinacam.protocol.ziot.SignalFrame
import app.openchinacam.protocol.ziot.SignalParser
import app.openchinacam.protocol.ziot.Ziot
import app.openchinacam.protocol.ziot.encodeSignal
import app.openchinacam.protocol.ziot.talkPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

sealed interface LinkEvent {
    data class Registered(val uid: String) : LinkEvent
    data object Disconnected : LinkEvent
    class Frame(val jpeg: ByteArray) : LinkEvent
    class Audio(val ulaw: ByteArray) : LinkEvent
    data class State(val values: Map<Int, Int>) : LinkEvent
}

interface CameraLink {
    val events: Flow<LinkEvent>
    fun start(scope: CoroutineScope)
    suspend fun stop()
    fun control(op: Int, arg: String = "")
    /** No-op if there is no 8885 session. */
    fun talk(alaw: ByteArray)
}

data class Ports(val signal: Int = 8882, val media: Int = 8885, val rtp: Int = 10000)

/** Kotlin port of fakesig.Session/Server: the phone plays the camera's cloud server. Delays are parameters so tests can shorten them. */
class ZiotCameraServer(
    val uid: String,
    ports: Ports = Ports(),
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
    private val startDelayMs: Long = 2000,
    private val controlDelayMs: Long = 500,
    private val keepaliveMs: Long = 5000,
) : CameraLink {
    /** The real ports once started (tests ask for 0). */
    @Volatile var boundPorts: Ports = ports
        private set
    private val requested = ports

    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events: Flow<LinkEvent> = _events

    private var signalServer: ServerSocket? = null
    private var mediaServer: ServerSocket? = null
    private var udp: DatagramSocket? = null
    private var root: Job? = null
    private var signal: Session? = null
    private var media: Session? = null
    @Volatile private var cameraIp: String? = null
    @Volatile private var stopped = false
    private var talkSeq = 1
    private var talkTs = 0L

    @Synchronized
    override fun start(scope: CoroutineScope) {
        check(root == null) { "already started" }
        val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(requested.signal)) }
        val ms = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(requested.media)) }
        val us = DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(requested.rtp)) }
        signalServer = ss; mediaServer = ms; udp = us
        boundPorts = Ports(ss.localPort, ms.localPort, us.localPort)
        val job = SupervisorJob(scope.coroutineContext[Job])
        root = job
        val sc = CoroutineScope(scope.coroutineContext + job + Dispatchers.IO)
        job.invokeOnCompletion { closeSockets() }
        sc.launch { accept(ss, true, sc) }
        sc.launch { accept(ms, false, sc) }
        sc.launch { receiveRtp(us) }
    }

    override suspend fun stop() {
        stopped = true
        val s = synchronized(this) { signal }
        if (s != null) {
            s.send(0x8301, Ziot.control(Ziot.OP_STOP))
            s.out.close()
            withTimeoutOrNull(1000) { s.writer?.join() } // let the stop frame flush
        }
        root?.cancel()
        closeSockets()
        synchronized(this) { signal?.close(); media?.close(); signal = null; media = null }
    }

    override fun control(op: Int, arg: String) {
        synchronized(this) { signal }?.send(0x8301, Ziot.control(op, arg))
    }

    override fun talk(alaw: ByteArray) {
        val m = synchronized(this) { media } ?: return
        val seq: Int; val ts: Long
        synchronized(this) { seq = talkSeq; ts = talkTs; talkSeq = (talkSeq + 1) and 0xFFFF; talkTs += alaw.size }
        m.send(0x8500, talkPacket(seq, ts, alaw))
    }

    private fun closeSockets() {
        for (c in listOf<java.io.Closeable?>(signalServer, mediaServer, udp)) try { c?.close() } catch (_: IOException) {}
    }

    private fun accept(server: ServerSocket, isSignal: Boolean, sc: CoroutineScope) {
        while (true) {
            val sock = try { server.accept() } catch (_: IOException) { return }
            sc.launch { Session(sock, isSignal, sc).run() }
        }
    }

    private fun receiveRtp(sock: DatagramSocket) {
        val asm = RtpAssembler()
        val buf = ByteArray(2048)
        val p = DatagramPacket(buf, buf.size)
        try {
            while (true) {
                p.length = buf.size
                sock.receive(p)
                if (p.address.hostAddress != cameraIp) continue
                when (val o = asm.push(buf, p.length)) {
                    is RtpOut.Jpeg -> _events.tryEmit(LinkEvent.Frame(o.bytes))
                    is RtpOut.Audio -> _events.tryEmit(LinkEvent.Audio(o.ulaw))
                    null -> {}
                }
            }
        } catch (_: IOException) {}
    }

    private inner class Session(val sock: Socket, val isSignal: Boolean, val sc: CoroutineScope) {
        @Volatile var camUid: String? = null
        private var seq = 1
        private var housekeeping = false
        val out = Channel<ByteArray>(Channel.UNLIMITED)
        private val jobs = ArrayList<Job>()
        var writer: Job? = null // one writer per session, so frames never interleave

        fun send(cmd: Int, data: ByteArray) {
            val f = synchronized(this) { seq = (seq + 1) and 0xFFFF; encodeSignal(SignalFrame(cmd, seq, camUid ?: uid, data)) }
            out.trySend(f)
        }

        fun close() {
            out.close()
            synchronized(jobs) { jobs.forEach { it.cancel() } }
            try { sock.close() } catch (_: IOException) {}
        }

        fun run() {
            writer = sc.launch {
                try { val os = sock.getOutputStream(); for (b in out) { os.write(b); os.flush() } } catch (_: IOException) {}
                finally { close() }
            }
            val parser = SignalParser()
            val buf = ByteArray(4096)
            try {
                val ins = sock.getInputStream()
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    for (f in parser.feed(buf, n)) onFrame(f)
                }
            } catch (_: IOException) {}
            finally { ended() }
        }

        private fun ended() {
            val wasCurrent: Boolean
            synchronized(this@ZiotCameraServer) {
                wasCurrent = if (isSignal) signal === this else media === this
                if (wasCurrent) if (isSignal) signal = null else media = null
            }
            if (isSignal && wasCurrent && camUid == uid && !stopped) _events.tryEmit(LinkEvent.Disconnected)
            close()
        }

        private fun launchJob(block: suspend () -> Unit) {
            val j = sc.launch { block() }
            synchronized(jobs) { jobs += j }
        }

        private fun onFrame(f: SignalFrame) {
            camUid = f.uid
            val own = f.uid == uid
            if (own) {
                val old: Session?
                synchronized(this@ZiotCameraServer) {
                    old = if (isSignal) signal else media
                    if (old !== this) if (isSignal) signal = this else media = this
                }
                if (old !== this) old?.close() // camera reconnected: the old socket is dead
            }
            when {
                f.cmd == 0x0001 && isSignal -> {
                    if (own) cameraIp = sock.inetAddress.hostAddress
                    val rp = Ziot.registerReply(f.seq, sock.localAddress.hostAddress ?: "", boundPorts.rtp, boundPorts.media)
                    send(0x8000, rp)
                    if (!housekeeping) {
                        housekeeping = true
                        launchJob { while (true) { delay(keepaliveMs); send(0x8002, Ziot.TOKEN.toByteArray()) } }
                    }
                    if (own) {
                        _events.tryEmit(LinkEvent.Registered(uid))
                        launchJob {
                            delay(startDelayMs)
                            send(0x8005, Ziot.TOKEN.toByteArray())
                            delay(controlDelayMs)
                            send(0x8301, Ziot.control(Ziot.OP_START))
                            send(0x8301, Ziot.control(Ziot.OP_QUALITY, "0"))
                        }
                    }
                }
                f.cmd == 0x0021 -> send(0x8021, Ziot.time(clock()))
                f.cmd and 0xFF00 == 0x1300 -> {} // ack of our 0x83xx
                else -> {
                    if (f.cmd == 0x0004 && own) _events.tryEmit(LinkEvent.State(Ziot.parseState(f.data)))
                    send(0x8001, Ziot.ack(f.seq, f.cmd))
                }
            }
        }
    }
}
