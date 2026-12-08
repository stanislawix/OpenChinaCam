package app.openchinacam.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asImageBitmap
import app.openchinacam.data.CameraRecord
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import app.openchinacam.ui.cameras.CameraDetailScreen
import app.openchinacam.ui.cameras.CamerasScreen
import app.openchinacam.ui.cameras.CamerasState
import app.openchinacam.platform.NearbyNetwork
import app.openchinacam.platform.Security
import app.openchinacam.platform.ScanState
import app.openchinacam.setup.InputError
import app.openchinacam.ui.setup.Phase
import app.openchinacam.ui.setup.ServerChoice
import app.openchinacam.ui.setup.SetupActions
import app.openchinacam.ui.setup.SetupContent
import app.openchinacam.ui.setup.SetupState
import app.openchinacam.ui.setup.Signature
import app.openchinacam.ui.setup.Step
import app.openchinacam.driver.SetupResult
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.live.LiveActions
import app.openchinacam.ui.live.LivePhase
import app.openchinacam.ui.live.LiveScreen
import app.openchinacam.ui.live.LiveState
import app.openchinacam.ui.theme.OccTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val BIG = "pl-w411dp-h914dp-xxhdpi"
private const val SMALL = "pl-w360dp-h640dp-xhdpi"

// Mockup sample data: fixtures only, never app defaults.
private val zone = ZoneId.of("Europe/Warsaw")
private val clock = Clock.fixed(Instant.parse("2026-12-07T11:30:00Z"), zone)
private val default = ServerAddress("192.168.0.50", 8882)
private fun at(s: String) = Instant.parse(s).toEpochMilli()
private val korytarz = CameraRecord("880012345678", "Korytarz", CameraFamily.ZIOT, CameraShape.BULB, "MyHomeNet", default.toString(), at("2026-12-07T11:27:00Z"), "ZIOTA_5C2E91")
private val garaz = CameraRecord("880087654321", "Garaż", CameraFamily.ICSEE, CameraShape.PTZ, "MyHomeNet-Garaz", default.toString(), at("2026-12-03T17:05:00Z"), "robot_D4E5F6")
private val strych = CameraRecord("880055501234", "Strych", CameraFamily.V380, CameraShape.CUBE, "MyHomeNet", VENDOR_SERVER.toString(), at("2026-11-28T10:00:00Z"), "MV12345")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    // Robolectric has no system bars: simulate the mockup's safe areas (measured from the shots) as padding.
    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit, top: Int = 0) {
        val bottom = if (name.endsWith("small")) 48 else 24
        rule.setContent {
            OccTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.padding(top = top.dp, bottom = bottom.dp)) { content() }
                }
            }
        }
        rule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    private fun list(dark: Boolean, state: CamerasState): @Composable () -> Unit = { CamerasScreen(state, {}, {}, {}, clock) }
    private val three = CamerasState(listOf(korytarz, garaz, strych), default, null, true)
    private val removed = CamerasState(listOf(korytarz, strych), default, garaz, true)
    private val empty = CamerasState(emptyList(), null, null, true)
    private val detail: @Composable () -> Unit = { CameraDetailScreen(garaz, default, {}, {}, {}, zone) }

    @Test @Config(qualifiers = BIG) fun listDarkBig() = shot("list-dark-big", true, list(true, three))
    @Test @Config(qualifiers = BIG) fun listLightBig() = shot("list-light-big", false, list(false, removed))
    @Test @Config(qualifiers = BIG) fun detailBig() = shot("detail-big", true, detail, 32)
    @Test @Config(qualifiers = BIG) fun emptyBig() = shot("empty-big", true, list(true, empty), 32)
    @Test @Config(qualifiers = SMALL) fun listDarkSmall() = shot("list-dark-small", true, list(true, three))
    @Test @Config(qualifiers = SMALL) fun listLightSmall() = shot("list-light-small", false, list(false, removed))
    @Test @Config(qualifiers = SMALL) fun detailSmall() = shot("detail-small", true, detail, 36)
    @Test @Config(qualifiers = SMALL) fun emptySmall() = shot("empty-small", true, list(true, empty), 36)

    // --- setup flow ---
    private val apZiot = NearbyNetwork("ZIOTA_880012345678", 2437, false, Security.OPEN, -50)
    private val apRobot = NearbyNetwork("robot_A1B2C3", 2412, false, Security.OPEN, -60)
    private val apUnknown = NearbyNetwork("HX-CAM-77", 2412, false, Security.OPEN, -62)
    private val home = NearbyNetwork("MyHomeNet", 2412, true, Security.WPA2, -50)
    private val homes = listOf(
        home, NearbyNetwork("MyHomeNet-Garaz", 2412, true, Security.WPA2, -75),
        NearbyNetwork("MyHomeNet-5G", 5180, true, Security.WPA2, -50), NearbyNetwork("Sasiad-2G4", 2412, true, Security.WPA2, -75),
    )
    private val base = SetupState(defaultServer = default, serverChoice = ServerChoice.MINE, selectedAp = apZiot, selectedTarget = home, password = "password12")
    private fun setup(st: SetupState, sig: Signature = Signature(0f, 0f, Phase.SENDING)): @Composable () -> Unit = { SetupContent(st, SetupActions(), sig) }
    private val find = base.copy(scan = ScanState.Results(listOf(apZiot, apRobot, apUnknown)))
    private val network = base.copy(step = Step.NETWORK, scan = ScanState.Results(homes + listOf(apZiot)))
    private val server = base.copy(step = Step.SERVER)
    private val phoneServer = server.copy(defaultServer = null, phoneIp = "192.168.0.23", serverChoice = ServerChoice.PHONE)
    private val sending = base.copy(step = Step.SEND, sending = true)
    private val done = base.copy(step = Step.DONE, result = SetupResult.Accepted("880012345678"), name = "Korytarz")

    @Test @Config(qualifiers = BIG) fun setupFindBig() = shot("setup-find-big", true, setup(find), 32)
    @Test @Config(qualifiers = BIG) fun setupNetworkBig() = shot("setup-network-big", true, setup(network), 32)
    @Test @Config(qualifiers = BIG) fun setupServerBig() = shot("setup-server-big", true, setup(server), 32)
    @Test @Config(qualifiers = BIG) fun setupServerPhoneBig() = shot("setup-server-phone-big", true, setup(phoneServer), 32)
    @Test @Config(qualifiers = BIG) fun setupSendBig() = shot("setup-send-big", true, setup(sending), 32)
    @Test @Config(qualifiers = BIG) fun setupTurnBig() =
        shot("setup-turn-big", true, setup(done, Signature(-32f, 0f, Phase.REPLY, LightState.HALF)), 32)
    @Test @Config(qualifiers = BIG) fun setupDoneBig() = shot("setup-done-big", true, setup(done, Signature(0f, 1f, Phase.READY)), 32)
    @Test @Config(qualifiers = BIG) fun setupFailBig() = shot(
        "setup-fail-big", true,
        setup(sending.copy(sending = false, result = SetupResult.Failure(app.openchinacam.driver.FailureReason.NO_REPLY)), Signature(0f, 0f, Phase.FAILED)), 32,
    )
    @Test @Config(qualifiers = BIG) fun setupPermissionBig() =
        shot("setup-permission-big", true, setup(find.copy(scan = ScanState.Problem(app.openchinacam.platform.ScanProblem.NO_PERMISSION))), 32)
    @Test @Config(qualifiers = SMALL) fun setupFindSmall() = shot("setup-find-small", true, setup(find), 36)
    @Test @Config(qualifiers = SMALL) fun setupNetworkSmall() = shot("setup-network-small", true, setup(network), 36)
    @Test @Config(qualifiers = SMALL) fun setupServerSmall() = shot("setup-server-small", true, setup(server), 36)
    @Test @Config(qualifiers = SMALL) fun setupServerPhoneSmall() = shot("setup-server-phone-small", true, setup(phoneServer), 36)
    @Test @Config(qualifiers = SMALL) fun setupSendSmall() = shot("setup-send-small", true, setup(sending), 36)
    @Test @Config(qualifiers = SMALL) fun setupTurnSmall() =
        shot("setup-turn-small", true, setup(done, Signature(-32f, 0f, Phase.REPLY, LightState.HALF)), 36)
    @Test @Config(qualifiers = SMALL) fun setupDoneSmall() = shot("setup-done-small", true, setup(done, Signature(0f, 1f, Phase.READY)), 36)

    // --- live view: frames are a generated gradient, never camera footage ---
    private val frame = android.graphics.Bitmap.createBitmap(640, 480, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
        val c = android.graphics.Canvas(b)
        c.drawRect(0f, 0f, 640f, 480f, android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 640f, 480f, 0xFFB5651D.toInt(), 0xFF3A1F0C.toInt(), android.graphics.Shader.TileMode.CLAMP)
        })
        c.drawRect(220f, 160f, 420f, 400f, android.graphics.Paint().apply { color = 0xFFE9DCC4.toInt() })
    }.asImageBitmap()
    private val liveSt = LiveState(LivePhase.LIVE, frame, fps = 8, cameraServer = "192.168.0.23:8882", phoneIp = null)
    private fun live(st: LiveState, small: Boolean, reveal: Float? = null, cam: CameraRecord = korytarz): @Composable () -> Unit = { LiveScreen(st, cam, LiveActions(), small, reveal) }
    private val designServer = korytarz.copy(server = "192.168.0.23:8882") // screen 11 shows cam.server; the design uses .23
    @Test @Config(qualifiers = BIG) fun live09Big() = shot("live-09-big", true, live(liveSt.copy(sound = true), false), 32)
    @Test @Config(qualifiers = BIG) fun live09aBig() = shot("live-09a-big", true, live(liveSt, false, 0.5f), 32)
    @Test @Config(qualifiers = BIG) fun live10Big() = shot("live-10-big", true, live(LiveState(), false), 32)
    @Test @Config(qualifiers = BIG) fun live11Big() = shot(
        "live-11-big", true, live(LiveState(LivePhase.NOT_REPORTING, phoneIp = "192.168.0.31"), false, cam = designServer), 32,
    )
    @Test @Config(qualifiers = BIG) fun live12Big() =
        shot("live-12-big", true, live(liveSt.copy(night = true, talking = true, talkLevel = 0.6f), false), 32)
    @Test @Config(qualifiers = BIG) fun live13Big() = shot("live-13-big", false, live(liveSt.copy(light = true), false), 32)
    @Test @Config(qualifiers = SMALL) fun live09Small() = shot("live-09-small", true, live(liveSt, true), 32)
    @Test @Config(qualifiers = SMALL) fun live09aSmall() = shot("live-09a-small", true, live(liveSt, true, 0.5f), 32)
    @Test @Config(qualifiers = SMALL) fun live10Small() = shot("live-10-small", true, live(LiveState(), true), 32)
    @Test @Config(qualifiers = SMALL) fun live11Small() = shot(
        "live-11-small", true, live(LiveState(LivePhase.NOT_REPORTING, phoneIp = "192.168.0.31"), true, cam = designServer), 32,
    )
    @Test @Config(qualifiers = SMALL) fun live12Small() =
        shot("live-12-small", true, live(liveSt.copy(night = true, talking = true, talkLevel = 0.6f), true), 32)
    @Test @Config(qualifiers = SMALL) fun live13Small() = shot("live-13-small", false, live(liveSt.copy(light = true), true), 32)
}
