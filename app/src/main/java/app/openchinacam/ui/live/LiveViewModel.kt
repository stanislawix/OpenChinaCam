package app.openchinacam.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openchinacam.data.CameraRecord
import app.openchinacam.data.DEFAULT_TALK_GAIN
import app.openchinacam.live.CameraLink
import app.openchinacam.live.LinkEvent
import app.openchinacam.protocol.ziot.Ziot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

interface AudioIo {
    fun play(ulaw: ByteArray)
    /** False if the mic could not be opened (permission denied). */
    fun startMic(gain: Int, onFrame: (alaw: ByteArray, level: Float) -> Unit): Boolean
    fun stopMic()
    fun release()
}

class LiveViewModel(
    cam: CameraRecord,
    private val link: CameraLink,
    private val decode: (ByteArray) -> androidx.compose.ui.graphics.ImageBitmap?,
    private val phoneIp: () -> String?,
    private val audio: AudioIo,
    /** App-level scope: the link outlives this VM so the camera STOP can flush after back-navigation. */
    private val linkScope: CoroutineScope,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) : ViewModel() {
    private val _state = MutableStateFlow(LiveState(cameraServer = cam.server))
    val state: StateFlow<LiveState> = _state

    private val _micDenied = Channel<Unit>(Channel.BUFFERED)
    val micDenied: Flow<Unit> = _micDenied.receiveAsFlow()

    private var startJob: Job? = null
    private var stopJob: Job? = null
    @Volatile private var started = false
    private var notReportingTimer: Job? = null
    private var silenceTimer: Job? = null
    private var fpsTicker: Job? = null
    private var registered = false
    private var moving = false
    private val frameTimes = ArrayDeque<Long>()

    /** Safe to call on every foreground transition. */
    fun onStart() {
        onStop0()
        registered = false
        _state.update { it.copy(phase = LivePhase.WAITING, phoneIp = null) }
        startJob = viewModelScope.launch {
            stopJob?.join() // a previous stop() may still be in flight; start() would throw "already started"
            // Subscribe before start(): Registered is not replayed.
            launch(start = CoroutineStart.UNDISPATCHED) { link.events.collect { onEvent(it) } }
            while (true) {
                try {
                    link.start(linkScope)
                    started = true
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) { // e.g. BindException: retry; the 20 s timer reports NOT_REPORTING
                    delay(1000)
                }
            }
        }
        armNotReporting()
        fpsTicker = viewModelScope.launch { while (true) { delay(1000); updateFps() } }
    }

    fun onStop() {
        onStop0()
        if (moving) release()
        talkStop()
        stopLink()
    }

    private fun stopLink() {
        started = false
        stopJob = linkScope.launch { link.stop() }
    }

    private fun onStop0() {
        startJob?.cancel(); notReportingTimer?.cancel(); silenceTimer?.cancel(); fpsTicker?.cancel()
    }

    override fun onCleared() {
        audio.release()
        if (started) stopLink()
    }

    private suspend fun onEvent(e: LinkEvent) {
        when (e) {
            is LinkEvent.Registered -> {
                registered = true
                notReportingTimer?.cancel()
                _state.update { if (it.phase == LivePhase.NOT_REPORTING) it.copy(phase = LivePhase.WAITING, phoneIp = null) else it }
            }
            is LinkEvent.Frame -> {
                val bmp = withContext(work) { decode(e.jpeg) } ?: return
                notReportingTimer?.cancel()
                synchronized(frameTimes) { frameTimes.addLast(nowMs()) }
                _state.update { it.copy(phase = LivePhase.LIVE, frame = bmp, phoneIp = null) }
                updateFps()
                silenceTimer?.cancel()
                silenceTimer = viewModelScope.launch {
                    delay(FRAME_TIMEOUT_MS)
                    _state.update { it.copy(phase = LivePhase.WAITING, fps = 0) }
                    lostCamera()
                }
            }
            is LinkEvent.Audio -> if (_state.value.sound) withContext(work) { audio.play(e.ulaw) }
            is LinkEvent.State -> _state.update {
                it.copy(
                    night = e.values[Ziot.ID_NIGHT]?.let { v -> v != 0 } ?: it.night, light = e.values[Ziot.ID_LIGHT]?.let { v -> v != 0 } ?: it.light,
                    flip = e.values[Ziot.ID_FLIP]?.let { v -> v != 0 } ?: it.flip,
                    mirror = e.values[Ziot.ID_MIRROR]?.let { v -> v != 0 } ?: it.mirror,
                )
            }
            LinkEvent.Disconnected -> lostCamera()
        }
    }

    private fun updateFps() {
        val cutoff = nowMs() - FPS_WINDOW_MS
        val n = synchronized(frameTimes) {
            while (frameTimes.isNotEmpty() && frameTimes.first() <= cutoff) frameTimes.removeFirst()
            frameTimes.size
        }
        val fps = Math.round(n / 2.0).toInt()
        _state.update { if (it.fps == fps) it else it.copy(fps = fps) }
    }

    /** Camera went quiet or dropped: it must register again, so the 20 s "not reporting" timer applies again. */
    private fun lostCamera() {
        registered = false
        armNotReporting()
    }

    private fun armNotReporting() {
        notReportingTimer?.cancel()
        if (registered) return
        notReportingTimer = viewModelScope.launch {
            delay(NOT_REPORTING_MS)
            _state.update { it.copy(phase = LivePhase.NOT_REPORTING, phoneIp = phoneIp()) }
        }
    }

    fun keepWaiting() {
        _state.update { it.copy(phase = LivePhase.WAITING, phoneIp = null) }
        armNotReporting()
    }

    fun move(d: Dir) {
        moving = true
        // Moves follow the picture: the raw picture is upside down, so with flip on (raw shown) up and down swap; mirror swaps left and right.
        val s = _state.value
        link.control(
            when (d) {
                Dir.UP -> if (s.flip) Ziot.OP_DOWN else Ziot.OP_UP
                Dir.DOWN -> if (s.flip) Ziot.OP_UP else Ziot.OP_DOWN
                Dir.LEFT -> if (s.mirror) Ziot.OP_RIGHT else Ziot.OP_LEFT
                Dir.RIGHT -> if (s.mirror) Ziot.OP_LEFT else Ziot.OP_RIGHT
            },
        )
    }

    fun release() {
        moving = false
        link.control(Ziot.OP_PTZ_STOP)
    }

    fun setNight(on: Boolean) {
        _state.update { it.copy(night = on) }
        link.control(Ziot.OP_NIGHT, if (on) "1" else "0")
    }

    fun setLight(on: Boolean) {
        _state.update { it.copy(light = on) }
        link.control(Ziot.OP_LIGHT, if (on) "1" else "0")
    }

    fun setFlip(on: Boolean) {
        _state.update { it.copy(flip = on) }
        link.control(Ziot.OP_FLIP, if (on) "1" else "0")
    }

    fun setMirror(on: Boolean) {
        _state.update { it.copy(mirror = on) }
        link.control(Ziot.OP_MIRROR, if (on) "1" else "0")
    }

    fun setSound(on: Boolean) = _state.update { it.copy(sound = on) }

    fun talkStart(gain: Int = DEFAULT_TALK_GAIN) {
        val ok = audio.startMic(gain) { alaw, level ->
            link.talk(alaw)
            _state.update { it.copy(talkLevel = level) }
        }
        _state.update { it.copy(talking = ok, talkLevel = 0f) }
        if (!ok) _micDenied.trySend(Unit)
    }

    fun talkStop() {
        if (!_state.value.talking) return
        audio.stopMic()
        _state.update { it.copy(talking = false, talkLevel = 0f) }
    }

    private companion object {
        const val FRAME_TIMEOUT_MS = 5_000L
        const val NOT_REPORTING_MS = 20_000L
        const val FPS_WINDOW_MS = 2_000L
    }
}
