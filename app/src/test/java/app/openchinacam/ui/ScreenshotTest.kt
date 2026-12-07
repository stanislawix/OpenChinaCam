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
import app.openchinacam.data.CameraRecord
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import app.openchinacam.ui.cameras.CameraDetailScreen
import app.openchinacam.ui.cameras.CamerasScreen
import app.openchinacam.ui.cameras.CamerasState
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
}
