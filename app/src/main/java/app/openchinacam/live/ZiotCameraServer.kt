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
import kotlinx.coroutines.CancellationException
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
import java.net.InetAddress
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
    private val sessionTimeoutMs: Int = 90_000, // idle limit for sessions without a slot; the slot holders (8882, and the silent 8885) are never timed out
) : CameraLink {
    /** The real ports once started (tests ask for 0). */
    @Volatile var boundPorts: Ports = ports
        private set
    private val requested = ports

    // Frame/Audio use tryEmit (dropped when full); Registered/Disconnected/State use emit (suspends, never lost).
    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.SUSPEND)
    override val events: Flow<LinkEvent> = _events

    private var signalServer: ServerSocket? = null
    private var mediaServer: ServerSocket? = null
    private var udp: DatagramSocket? = null
    private var root: Job? = null
    private var signal: Session? = null
    private var media: Session? = null
    private val all = HashSet<Session>() // every accepted session, so stop() leaks nothing
    @Volatile private var cameraIp: String? = null
    @Volatile private var stopped = false
    private var talkSeq = 1
    private var talkTs = 0L

    private companion object {
        const val OUT_CAPACITY = 256
        const val MAX_SESSIONS = 4 // per TCP port
    }

    private fun any(port: Int) = InetSocketAddress(InetAddress.getByName("0.0.0.0"), port)

    @Synchronized
    override fun start(scope: CoroutineScope) {
        check(root == null) { "already started" }
        var ss: ServerSocket? = null
        var ms: ServerSocket? = null
        var us: DatagramSocket? = null
        try {
            ss = ServerSocket().apply { reuseAddress = true; bind(any(requested.signal)) }
            ms = ServerSocket().apply { reuseAddress = true; bind(any(requested.media)) }
            us = DatagramSocket(null).apply { bind(any(requested.rtp)) } // no reuseAddress: nobody else may co-bind the stream port
        } catch (e: Exception) {
            for (c in listOf<java.io.Closeable?>(ss, ms, us)) try { c?.close() } catch (_: IOException) {}
            throw e
        }
        stopped = false
        signalServer = ss; mediaServer = ms; udp = us
        boundPorts = Ports(ss.localPort, ms.localPort, us.localPort)
        val job = SupervisorJob(scope.coroutineContext[Job])
        root = job
        val sc = CoroutineScope(scope.coroutineContext + job + Dispatchers.IO)
        job.invokeOnCompletion { closeAll(ss, ms, us) }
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
        val job: Job?
        val sessions: List<Session>
        synchronized(this) {
            job = root
            job?.cancel() // from here on, accept() refuses new sessions
            closeAll(signalServer, mediaServer, udp)
            sessions = all.toList(); all.clear()
            signal = null; media = null; cameraIp = null
            root = null; signalServer = null; mediaServer = null; udp = null
            talkSeq = 1; talkTs = 0
        }
        sessions.forEach { it.close() }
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

    private fun closeAll(vararg cs: java.io.Closeable?) {
        for (c in cs) try { c?.close() } catch (_: IOException) {}
    }

    private suspend fun accept(server: ServerSocket, isSignal: Boolean, sc: CoroutineScope) {
        while (!server.isClosed) {
            val sock = try { server.accept() } catch (_: IOException) { if (!server.isClosed) delay(50); continue }
            try {
                sock.soTimeout = sessionTimeoutMs
                val s = Session(sock, isSignal, sc)
                val ok = synchronized(this) {
                    (sc.coroutineContext[Job]?.isActive == true && all.count { it.isSignal == isSignal } < MAX_SESSIONS)
                        .also { if (it) all += s }
                }
                if (!ok) { s.close(); continue }
                sc.launch { s.run() }
            } catch (e: Exception) {
                try { sock.close() } catch (_: IOException) {}
            }
        }
    }

    private suspend fun receiveRtp(sock: DatagramSocket) {
        val asm = RtpAssembler()
        val buf = ByteArray(2048)
        val p = DatagramPacket(buf, buf.size)
        while (!sock.isClosed) {
            try {
                p.length = buf.size
                sock.receive(p)
                if (p.address.hostAddress != cameraIp) continue
                when (val o = asm.push(buf, p.length)) {
                    is RtpOut.Jpeg -> _events.tryEmit(LinkEvent.Frame(o.bytes))
                    is RtpOut.Audio -> _events.tryEmit(LinkEvent.Audio(o.ulaw))
                    null -> {}
                }
            } catch (_: IOException) { if (!sock.isClosed) delay(50)
            } catch (_: Exception) { /* bad packet: carry on */ }
        }
    }

    private inner class Session(val sock: Socket, val isSignal: Boolean, val sc: CoroutineScope) {
        @Volatile var camUid: String? = null
        @Volatile var closed = false
        private var seq = 1
        private var housekeeping = false
        val out = Channel<ByteArray>(OUT_CAPACITY)
        private val jobs = ArrayList<Job>()
        @Volatile var writer: Job? = null // one writer per session, so frames never interleave

        fun send(cmd: Int, data: ByteArray) {
            val f = synchronized(this) { seq = (seq + 1) and 0xFFFF; encodeSignal(SignalFrame(cmd, seq, camUid ?: uid, data)) }
            if (out.trySend(f).isFailure) close() // closed, or a client that never reads: drop it rather than queue forever
        }

        fun close() {
            closed = true
            out.close()
            synchronized(jobs) { jobs.forEach { it.cancel() } }
            try { sock.close() } catch (_: IOException) {}
        }

        suspend fun run() {
            writer = sc.launch {
                try { val os = sock.getOutputStream(); for (b in out) { os.write(b); os.flush() } } catch (_: IOException) {}
                finally { close() }
            }
            val parser = SignalParser()
            val buf = ByteArray(4096)
            try {
                val ins = sock.getInputStream()
                while (true) {
                    val n = try { ins.read(buf) } catch (_: java.net.SocketTimeoutException) {
                        // The camera says nothing on 8885 after its hello: a slot holder stays open, anything else is idle junk.
                        if (synchronized(this@ZiotCameraServer) { signal === this || media === this }) continue else break
                    }
                    if (n < 0) break
                    for (f in parser.feed(buf, n)) onFrame(f)
                }
            } catch (e: CancellationException) { throw e
            } catch (_: Exception) { // IOException or a bug: drop this session, keep serving
            } finally { ended() }
        }

        private suspend fun ended() {
            val wasCurrent: Boolean
            synchronized(this@ZiotCameraServer) {
                all -= this
                wasCurrent = if (isSignal) signal === this else media === this
                if (wasCurrent) if (isSignal) signal = null else media = null
            }
            try {
                if (isSignal && wasCurrent && camUid == uid && !stopped) _events.emit(LinkEvent.Disconnected)
            } finally { close() }
        }

        private fun launchJob(block: suspend () -> Unit) {
            val j = sc.launch { block() }
            synchronized(jobs) { jobs += j }
        }

        private suspend fun onFrame(f: SignalFrame) {
            camUid = f.uid
            val own = f.uid == uid && (isSignal || sock.inetAddress.hostAddress == cameraIp) // media from another IP is a spoof
            if (own) {
                var old: Session? = null
                val proceed = synchronized(this@ZiotCameraServer) {
                    if (closed) false else {
                        old = if (isSignal) signal else media
                        if (old !== this) if (isSignal) signal = this else media = this
                        true
                    }
                }
                if (!proceed) return // superseded or closed: must not take the slot back
                if (old !== this) old?.close() // camera reconnected: the old socket is dead
            } else if (closed) return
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
                        launchJob {
                            delay(startDelayMs)
                            send(0x8005, Ziot.TOKEN.toByteArray())
                            delay(controlDelayMs)
                            send(0x8301, Ziot.control(Ziot.OP_START))
                            send(0x8301, Ziot.control(Ziot.OP_QUALITY, "0"))
                        }
                        _events.emit(LinkEvent.Registered(uid))
                    }
                }
                f.cmd == 0x0021 -> send(0x8021, Ziot.time(clock()))
                f.cmd and 0xFF00 == 0x1300 -> {} // ack of our 0x83xx
                else -> {
                    send(0x8001, Ziot.ack(f.seq, f.cmd))
                    if (f.cmd == 0x0004 && own) _events.emit(LinkEvent.State(Ziot.parseState(f.data)))
                }
            }
        }
    }
}
