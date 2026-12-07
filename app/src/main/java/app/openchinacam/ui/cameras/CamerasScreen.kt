package app.openchinacam.ui.cameras

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.data.CameraRecord
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.LightState
import app.openchinacam.driver.CameraShape
import app.openchinacam.ui.theme.Dimens
import java.time.Clock

val Tnum = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun shapeLabel(s: CameraShape) = stringResource(
    when (s) {
        CameraShape.BULB -> R.string.shape_bulb
        CameraShape.DOME -> R.string.shape_dome
        CameraShape.PTZ -> R.string.shape_ptz
        CameraShape.BULLET -> R.string.shape_bullet
        CameraShape.CUBE -> R.string.shape_cube
    },
)

@Composable
private fun listDate(ms: Long, clock: Clock) = when (val d = formatListDate(ms, clock.instant(), clock.zone)) {
    is ListDate.Today -> stringResource(R.string.list_today, d.time)
    is ListDate.Day -> d.text
}

/** Row glyph and family glyph share one lamp viewport; only the alignment differs. */
private val GlyphView = Rect(64f, 30f, 176f, 160f)

@Composable
fun CamerasScreen(
    state: CamerasState,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onUndo: () -> Unit,
    clock: Clock = Clock.systemDefaultZone(),
) {
    if (!state.loaded) return
    if (state.cameras.isEmpty()) EmptyScreen(onAdd) else ListScreen(state, onAdd, onOpen, onUndo, clock)
}

@Composable
private fun AddButton(onAdd: () -> Unit, modifier: Modifier = Modifier) = Button(
    onClick = onAdd,
    modifier = modifier.fillMaxWidth().height(56.dp),
    shape = CircleShape,
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
) { Text(stringResource(R.string.add_camera), style = MaterialTheme.typography.labelLarge) }

@Composable
private fun ListScreen(state: CamerasState, onAdd: () -> Unit, onOpen: (String) -> Unit, onUndo: () -> Unit, clock: Clock) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val small = maxHeight < 700.dp
        Column(Modifier.fillMaxSize()) {
            // Hero is drawn first and does not clip: its cone spills over the first row.
            Box(Modifier.fillMaxWidth().height(if (small) 170.dp else 300.dp)) {
                CameraArt(
                    state.cameras.first().shape, LightState.ON,
                    Modifier.fillMaxSize().graphicsLayer {
                        if (small) {
                            transformOrigin = TransformOrigin(1f, 0f)
                            scaleX = .72f; scaleY = .72f
                            translationX = 22.dp.toPx(); translationY = 74.dp.toPx()
                        }
                    },
                    viewport = Rect(0f, -30f, 270f, 270f), alignment = Alignment.TopEnd, cord = 10f, spill = 100f,
                )
                Column(Modifier.align(Alignment.BottomStart).padding(start = Dimens.margin, end = Dimens.margin, bottom = 20.dp)) {
                    Text(stringResource(R.string.cameras_title), style = MaterialTheme.typography.displayLarge)
                    val n = pluralStringResource(R.plurals.cameras_configured, state.cameras.size, state.cameras.size)
                    Text(
                        state.defaultServer?.let { stringResource(R.string.cameras_default_server, n, it.toString()) } ?: n,
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = scheme.onSurfaceVariant,
                    )
                }
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = Dimens.margin), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 12.dp)) {
                items(state.cameras, key = { it.uid }) { cam ->
                    val first = cam == state.cameras.first()
                    if (!first) HorizontalDivider(color = scheme.outlineVariant)
                    CameraRow(cam, state, clock, onOpen)
                }
            }
            AddButton(onAdd, Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 12.dp, bottom = 16.dp).navigationBarsPadding())
        }
        state.lastRemoved?.let {
            UndoSnack(
                stringResource(R.string.removed_snack, it.name), onUndo,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 88.dp),
            )
        }
    }
}

@Composable
private fun CameraRow(cam: CameraRecord, state: CamerasState, clock: Clock, onOpen: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val sub = rowSubtitle(cam, state.defaultServer)
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(cam.uid) }.padding(top = 22.dp, bottom = 23.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CameraArt(
            cam.shape, LightState.OFF, Modifier.size(width = 44.dp, height = 56.dp),
            mono = scheme.onSurfaceVariant, viewport = GlyphView, alignment = Alignment.Center, cord = 30f, cut = scheme.background,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).height(53.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(cam.name, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Text(
                    listDate(cam.configuredAtEpochMs, clock), Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = scheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val sec = MaterialTheme.typography.bodyMedium
                Text(
                    shapeLabel(sub.shape) + if (sub.isVendor || sub.otherServer != null) " · " else "",
                    style = sec, color = scheme.onSurfaceVariant,
                )
                if (sub.isVendor) {
                    Icon(painterResource(R.drawable.sym_cloud), null, Modifier.size(18.dp), tint = scheme.onSurface)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.vendor_cloud), style = sec, fontWeight = FontWeight.Medium, color = scheme.onSurface)
                }
                sub.otherServer?.let {
                    Text(stringResource(R.string.other_server, it), style = sec.merge(Tnum), color = scheme.onSurface)
                }
            }
        }
    }
}

@Composable
fun UndoSnack(message: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().height(48.dp).background(scheme.inverseSurface, RoundedCornerShape(8.dp)).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = scheme.inverseOnSurface)
        Box(Modifier.height(48.dp).clickable(onClick = onUndo).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.undo), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                textDecoration = TextDecoration.Underline, color = scheme.inverseOnSurface,
            )
        }
    }
}

@Composable
private fun EmptyScreen(onAdd: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth()) {
            CameraArt(
                CameraShape.BULB, LightState.OFF,
                Modifier.weight(1f).fillMaxWidth().statusBarsPadding().padding(top = 8.dp),
                viewport = Rect(40f, 0f, 200f, 200f), alignment = Alignment.Center, cord = 0f,
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Dimens.margin).padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom,
            ) {
                listOf(CameraShape.DOME, CameraShape.PTZ, CameraShape.BULLET, CameraShape.CUBE).forEach {
                    CameraArt(
                        it, LightState.OFF, Modifier.size(width = 52.dp, height = 60.dp).clipToBounds(), // lampbox clips, row glyphs don't
                        mono = scheme.onSurfaceVariant, viewport = GlyphView, alignment = Alignment.BottomCenter, cord = 30f, cut = scheme.background,
                    )
                }
            }
        }
        Column(Modifier.padding(horizontal = Dimens.margin)) {
            Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading))
            Text(
                stringResource(R.string.empty_body), Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant,
            )
        }
        AddButton(onAdd, Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 32.dp, bottom = 16.dp).navigationBarsPadding())
    }
}
