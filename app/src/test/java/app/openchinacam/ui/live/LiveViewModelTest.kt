package app.openchinacam.ui.live

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.openchinacam.data.CameraRecord
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.live.CameraLink
import app.openchinacam.live.LinkEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class FakeLink : CameraLink {
    val flow = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 64)
    override val events = flow
    val log = mutableListOf<String>()
    var subscribedAtStart = false
    var running = false
    var failStarts = 0
    var stopDelay = 0L
    override fun start(scope: CoroutineScope) {
        if (failStarts > 0) { failStarts--; throw IllegalStateException("bind") }
        check(!running) { "already started" }
        running = true
        subscribedAtStart = flow.subscriptionCount.value > 0; log += "start"
    }
    override suspend fun stop() { delay(stopDelay); running = false; log += "stop" }
    override fun control(op: Int, arg: String) { log += "c%02x%s".format(op, if (arg.isEmpty()) "" else ":$arg") }
    override fun talk(alaw: ByteArray) { log += "talk" }
}

private class FakeAudio(var micOk: Boolean = true) : AudioIo {
    val played = mutableListOf<ByteArray>()
    var onFrame: ((ByteArray, Float) -> Unit)? = null
    var micStopped = 0
    override fun play(ulaw: ByteArray) { played += ulaw }
    var gain = 0
    override fun startMic(gain: Int, onFrame: (ByteArray, Float) -> Unit): Boolean { this.gain = gain; this.onFrame = onFrame; return micOk }
    override fun stopMic() { micStopped++ }
    override fun release() {}
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val link = FakeLink()
    private val audio = FakeAudio()
    private val bmp = ImageBitmap(1, 1)
    private val cam = CameraRecord("u", "n", CameraFamily.ZIOT, CameraShape.entries.first(), "s", "1.2.3.4:8882", 0, "ap")
    private var ip: String? = "192.168.0.7"

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm() = LiveViewModel(cam, link, { bmp }, { ip }, audio, CoroutineScope(dispatcher), dispatcher, { dispatcher.scheduler.currentTime })
    private fun TestScope.ms(t: Long) { advanceTimeBy(t); runCurrent() }
    private suspend fun LiveViewModel.send(e: LinkEvent) { link.flow.emit(e); dispatcher.scheduler.runCurrent() }
    private fun frame() = LinkEvent.Frame(byteArrayOf(1))

    @Test fun frameMakesLiveAndSubscribesBeforeStart() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        assertTrue(link.subscribedAtStart)
        assertEquals(LivePhase.WAITING, v.state.value.phase)
        assertEquals("1.2.3.4:8882", v.state.value.cameraServer)
        v.send(frame())
        assertEquals(LivePhase.LIVE, v.state.value.phase)
        assertEquals(bmp, v.state.value.frame)
        v.onStop()
    }

    @Test fun notReportingAfter20sAndKeepWaiting() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        ms(19_999); assertEquals(LivePhase.WAITING, v.state.value.phase)
        ms(1); assertEquals(LivePhase.NOT_REPORTING, v.state.value.phase)
        assertEquals("192.168.0.7", v.state.value.phoneIp)
        v.keepWaiting(); assertEquals(LivePhase.WAITING, v.state.value.phase)
        ms(19_000); assertEquals(LivePhase.WAITING, v.state.value.phase)
        ms(1_000); assertEquals(LivePhase.NOT_REPORTING, v.state.value.phase)
        v.onStop()
    }

    @Test fun registeredPreventsNotReporting() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        ms(15_000); v.send(LinkEvent.Registered("u"))
        ms(10_000); assertEquals(LivePhase.WAITING, v.state.value.phase)
        v.onStop()
    }

    @Test fun silenceReturnsToWaiting() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.send(frame()); ms(4_999); assertEquals(LivePhase.LIVE, v.state.value.phase)
        ms(1); assertEquals(LivePhase.WAITING, v.state.value.phase)
        v.onStop()
    }

    @Test fun ptzAndStopOrdering() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.move(Dir.UP); v.release()
        assertEquals(listOf("start", "c0e", "c12"), link.log)
        v.move(Dir.LEFT); v.onStop(); runCurrent()
        assertEquals(listOf("start", "c0e", "c12", "c10", "c12", "stop"), link.log)
        assertEquals(0, audio.micStopped) // not talking
    }

    @Test fun lightOptimisticThenStateOverrides() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.setLight(true)
        assertTrue(v.state.value.light); assertTrue("c15:1" in link.log)
        v.send(LinkEvent.State(mapOf(8 to 0))); assertFalse(v.state.value.light)
        v.onStop()
    }

    @Test fun flipFromCameraStateSwapsTilt() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.send(LinkEvent.State(mapOf(6 to 1))); assertTrue(v.state.value.flip)
        v.move(Dir.UP); v.move(Dir.DOWN)
        v.setFlip(false)
        assertFalse(v.state.value.flip)
        v.move(Dir.UP)
        assertEquals(listOf("start", "c0f", "c0e", "c08:0", "c0e"), link.log)
        v.send(LinkEvent.State(mapOf(7 to 1))); assertTrue(v.state.value.mirror)
        v.move(Dir.LEFT); v.setMirror(false); v.move(Dir.LEFT)
        assertEquals(listOf("c11", "c09:0", "c10"), link.log.takeLast(3))
        v.onStop()
    }

    @Test fun soundOffMutesAudio() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.send(LinkEvent.Audio(byteArrayOf(1))); assertEquals(1, audio.played.size)
        v.setSound(false); v.send(LinkEvent.Audio(byteArrayOf(1))); assertEquals(1, audio.played.size)
        v.onStop()
    }

    @Test fun micDeniedEmitsOnce() = runTest(dispatcher) {
        audio.micOk = false
        val v = vm()
        v.talkStart()
        assertFalse(v.state.value.talking)
        v.micDenied.first()
    }

    @Test fun talkSendsFramesAndStops() = runTest(dispatcher) {
        val v = vm(); v.talkStart(10)
        assertTrue(v.state.value.talking); assertEquals(10, audio.gain)
        audio.onFrame!!(byteArrayOf(1), 0.5f)
        assertTrue("talk" in link.log); assertEquals(0.5f, v.state.value.talkLevel)
        v.talkStop(); assertFalse(v.state.value.talking); assertEquals(1, audio.micStopped)
    }

    @Test fun fps16FramesIn2sIs8() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        repeat(16) { v.send(frame()); ms(120) }
        assertEquals(8, v.state.value.fps)
        v.onStop()
    }

    @Test fun clearingRightAfterStopStillStopsLink() = runTest(dispatcher) {
        val store = ViewModelStore()
        @Suppress("UNCHECKED_CAST")
        val v = ViewModelProvider(store, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T = vm() as T
        })[LiveViewModel::class.java]
        v.onStart(); runCurrent()
        v.onStop(); store.clear(); runCurrent()
        assertTrue("stop" in link.log)
    }

    @Test fun startWaitsForSlowStop() = runTest(dispatcher) {
        link.stopDelay = 1000
        val v = vm(); v.onStart(); runCurrent()
        v.onStop(); runCurrent()
        v.onStart(); runCurrent()
        assertEquals(listOf("start"), link.log)
        ms(1000)
        assertEquals(listOf("start", "stop", "start"), link.log)
        v.onStop()
    }

    @Test fun startFailureIsRetriedAfter1s() = runTest(dispatcher) {
        link.failStarts = 1
        val v = vm(); v.onStart(); runCurrent()
        assertTrue("start" !in link.log)
        ms(1000)
        assertEquals(listOf("start"), link.log)
        v.onStop()
    }

    @Test fun stopWhileTalkingStopsMic() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.talkStart(); v.onStop()
        assertEquals(1, audio.micStopped)
    }

    @Test fun cameraLostMidViewReportsNotReporting() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.send(LinkEvent.Registered("u")); v.send(frame())
        ms(5_000); assertEquals(LivePhase.WAITING, v.state.value.phase)
        ms(19_999); assertEquals(LivePhase.WAITING, v.state.value.phase)
        ms(1); assertEquals(LivePhase.NOT_REPORTING, v.state.value.phase)
        v.onStop()
    }

    @Test fun disconnectedReportsNotReportingAfter20s() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        v.send(LinkEvent.Registered("u"))
        v.send(LinkEvent.Disconnected)
        ms(19_999); assertEquals(LivePhase.WAITING, v.state.value.phase)
        ms(1); assertEquals(LivePhase.NOT_REPORTING, v.state.value.phase)
        v.onStop()
    }

    @Test fun registeredLeavesNotReporting() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        ms(20_000); assertEquals(LivePhase.NOT_REPORTING, v.state.value.phase)
        v.send(LinkEvent.Registered("u")); assertEquals(LivePhase.WAITING, v.state.value.phase)
        v.onStop()
    }

    @Test fun fpsDecaysToZero() = runTest(dispatcher) {
        val v = vm(); v.onStart(); runCurrent()
        repeat(16) { v.send(frame()); ms(120) }
        assertEquals(8, v.state.value.fps)
        ms(3_000); assertEquals(0, v.state.value.fps)
        v.onStop()
    }
}
