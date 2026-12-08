package app.openchinacam.ui.live

import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.openchinacam.R
import app.openchinacam.data.CameraRecord
import app.openchinacam.driver.CameraShape
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.cone
import app.openchinacam.ui.cameras.Tnum
import app.openchinacam.ui.setup.BottomBar
import app.openchinacam.ui.setup.GoButton
import app.openchinacam.ui.theme.Dimens
import app.openchinacam.ui.theme.OccTheme
import kotlin.math.abs

class LiveActions(
    val onBack: () -> Unit = {},
    val onDetails: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onMove: (Dir) -> Unit = {},
    val onRelease: () -> Unit = {},
    val onSound: (Boolean) -> Unit = {},
    val onNight: (Boolean) -> Unit = {},
    val onLight: (Boolean) -> Unit = {},
    val onFlip: (Boolean) -> Unit = {},
    val onMirror: (Boolean) -> Unit = {},
    val onTalkGain: (Int) -> Unit = {},
    val onTalkPress: () -> Unit = {},
    val onTalkRelease: () -> Unit = {},
    val onReconfigure: () -> Unit = {},
    val onKeepWaiting: () -> Unit = {},
)

private val VideoBlack = Color(0xFF0A0908)
private val OnVideo = Color(0xFFF4EEE5)
private const val REVEAL_MS = 700
private const val LAMP_FADE_MS = 300

/**
 * Stateless live screen. [revealT] pins the WAITING -> LIVE reveal at that time fraction (screenshots);
 * null runs the real animation when a frame arrives after waiting.
 */
@Composable
fun LiveScreen(state: LiveState, cam: CameraRecord, a: LiveActions, small: Boolean, revealT: Float? = null, snackbar: SnackbarHostState? = null) {
    val live = state.phase == LivePhase.LIVE
    val reveal = rememberReveal(live, revealT)
    val revealing = reveal.t < 1f || reveal.lamp > 0f
    val enabled = live && !revealing
    var settings by remember { mutableStateOf(false) }
    if (settings) LiveSettingsSheet(state, cam.talkGain, a, onDismiss = { settings = false })
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(cam.name, showMark = live && !revealing, onSettings = { settings = true }, a)
            if (state.phase == LivePhase.NOT_REPORTING) Problem(state, cam.server, small, a) else {
                Video(state, cam, small, reveal, a)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!small) {
                        if (enabled) Text(
                            stringResource(R.string.live_hint), Modifier.fillMaxWidth().padding(start = Dimens.margin, end = Dimens.margin, top = 12.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PtzPad(enabled, a.onMove, a.onRelease, Modifier.padding(top = 16.dp))
                    }
                    CameraToggles(state, enabled, small, a, Modifier.fillMaxWidth().padding(horizontal = Dimens.margin).padding(top = if (small) 12.dp else 24.dp))
                }
                if (state.talking) LevelBar(state.talkLevel)
                BottomBar { TalkButton(state.talking, enabled, a.onTalkPress, a.onTalkRelease) }
            }
        }
        if (snackbar != null) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 88.dp, start = 16.dp, end = 16.dp))
    }
}

@Composable
private fun TopBar(title: String, showMark: Boolean, onSettings: () -> Unit, a: LiveActions) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(a.onBack, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.sym_arrow_back), stringResource(R.string.back)) }
        if (showMark) LensMark(Modifier.padding(start = 6.dp))
        Text(title, Modifier.weight(1f).padding(start = if (showMark) 6.dp else 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Box {
            IconButton({ menu = true }, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.sym_more_vert), stringResource(R.string.more_options)) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.live_details)) },
                    leadingIcon = { Icon(painterResource(R.drawable.sym_info), null) },
                    onClick = { menu = false; a.onDetails() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.live_settings)) },
                    leadingIcon = { Icon(painterResource(R.drawable.sym_tune), null) },
                    onClick = { menu = false; onSettings() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove_from_list)) },
                    leadingIcon = { Icon(painterResource(R.drawable.sym_delete), null) },
                    onClick = { menu = false; a.onRemove() },
                )
            }
        }
    }
}

/** The lit lens next to the title: mockup "mark", 22x26dp (mount, disc, lens, a short cone below). */
@Composable
private fun LensMark(modifier: Modifier) {
    val light = MaterialTheme.colorScheme.surface.luminance() >= .5f
    Canvas(modifier.size(width = 22.dp, height = 26.dp)) {
        val u = 1.dp.toPx()
        val cx = size.width / 2
        val c = Offset(cx, 11.5f * u)
        drawPath(
            Path().apply { moveTo(cx - 2 * u, 16 * u); lineTo(cx - 7 * u, size.height); lineTo(cx + 7 * u, size.height); lineTo(cx + 2 * u, 16 * u); close() },
            Brush.verticalGradient(0f to Color(0xFFF0A03C).copy(alpha = if (light) .2f else .45f), 1f to Color.Transparent, startY = 16 * u, endY = size.height),
        )
        drawRoundRect(if (light) Color(0xFF3A322B) else Color(0xFF4A4037), Offset(cx - 4.5f * u, 0f), Size(9 * u, 2.2f * u), CornerRadius(u))
        drawLine(if (light) Color(0xFF3A322B) else Color(0xFF4A4037), Offset(cx, 2 * u), Offset(cx, 5.5f * u), 1.4f * u)
        drawCircle(if (light) Color.White else Color(0xFFF7F2EA), 6.4f * u, c)
        if (light) drawCircle(Color(0xFFBDB2A3), 6.4f * u, c, style = Stroke(.5f * u))
        drawCircle(Color(0xFF1B1714), 3.8f * u, c)
        drawCircle(Color(0xFF2C2620), 2.2f * u, c)
        drawCircle(Color(0xFFF0A03C), .9f * u, Offset(c.x + .9f * u, c.y - .9f * u))
    }
}

/** Progress of the WAITING -> LIVE reveal (0..1 clip widening, then lamp alpha 1..0). */
private class Reveal(val t: Float, val lamp: Float)

@Composable
private fun rememberReveal(live: Boolean, pinned: Float?): Reveal {
    if (pinned != null) return Reveal(FastOutSlowInEasing.transform(pinned), 1f)
    val ctx = LocalContext.current
    val t = remember { Animatable(1f) }
    val lamp = remember { Animatable(0f) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(live) {
        if (!live) { waited = true; t.snapTo(1f); lamp.snapTo(0f); return@LaunchedEffect }
        val animate = waited && Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        if (!animate) return@LaunchedEffect
        waited = false
        lamp.snapTo(1f); t.snapTo(0f)
        t.animateTo(1f, tween(REVEAL_MS, easing = FastOutSlowInEasing))
        lamp.animateTo(0f, tween(LAMP_FADE_MS))
    }
    return Reveal(t.value, lamp.value)
}

@Composable
private fun Video(state: LiveState, cam: CameraRecord, small: Boolean, reveal: Reveal, a: LiveActions) {
    val live = state.phase == LivePhase.LIVE
    val enabled = live && reveal.t >= 1f
    val slop = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    val onMove by rememberUpdatedState(a.onMove)
    val onRelease by rememberUpdatedState(a.onRelease)
    Box(
        Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(VideoBlack).clipToBounds().pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val id = awaitFirstDown(requireUnconsumed = false).id
                var total = Offset.Zero
                var dir: Dir? = null
                // finally: pointerInput restarts when `enabled` flips mid-drag, so release must not depend on the loop ending.
                try {
                    do {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == id } ?: break
                        if (dir == null) {
                            total += ch.positionChange()
                            if (total.getDistance() > slop) {
                                // map-like: dragging the picture left turns the camera right, dragging up turns it down
                                dir = if (abs(total.x) > abs(total.y)) (if (total.x < 0) Dir.RIGHT else Dir.LEFT) else (if (total.y < 0) Dir.DOWN else Dir.UP)
                                onMove(dir)
                            }
                        }
                        if (dir != null) ch.consume()
                    } while (ch.pressed)
                } finally {
                    if (dir != null) onRelease()
                }
            }
        },
    ) {
        if (live) {
            val frame = state.frame
            if (frame != null) Image(
                frame, stringResource(R.string.live_video_desc, cam.name), Modifier.fillMaxSize().revealClip(reveal.t).graphicsLayer { if (!state.flip) scaleY = -1f; if (state.mirror) scaleX = -1f },
                contentScale = ContentScale.Crop, colorFilter = if (state.night) NightFilter else null,
            )
            if (reveal.lamp > 0f) OccTheme(dark = true) {
                CameraArt(
                    CameraShape.BULB, LightState.ON, Modifier.align(Alignment.TopCenter).offset(y = (-6).dp).size(72.dp).alpha(reveal.lamp),
                    viewport = Rect(60f, 20f, 180f, 150f), alignment = Alignment.TopCenter, cord = 20f,
                )
            }
            if (reveal.t >= 1f) {
                if (small) {
                    EdgeArrow(Dir.UP, enabled, a.onMove, a.onRelease, Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
                    EdgeArrow(Dir.DOWN, enabled, a.onMove, a.onRelease, Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
                    EdgeArrow(Dir.LEFT, enabled, a.onMove, a.onRelease, Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
                    EdgeArrow(Dir.RIGHT, enabled, a.onMove, a.onRelease, Modifier.align(Alignment.CenterEnd).padding(end = 4.dp))
                }
                Pill(state, small, Modifier.align(if (small) Alignment.TopStart else Alignment.BottomStart).padding(start = 16.dp, top = 12.dp, bottom = 12.dp))
            }
        } else if (state.phase == LivePhase.WAITING) Waiting(Modifier.fillMaxSize())
    }
}

/** Clips to the lamp's cone, widening from nothing to the whole frame as [t] goes 0..1; no clip at 1. */
private fun Modifier.revealClip(t: Float): Modifier = if (t >= 1f) this else drawWithContent {
    // Apex under the lamp lens; 44 degrees half-angle over a long cone covers the 4:3 frame at the end.
    val c = cone(Offset(size.width / 2, size.height * .06f), 0f, size.height * 2f, 44f * t)
    clipPath(Path().apply { moveTo(c.apex.x, c.apex.y); lineTo(c.left.x, c.left.y); lineTo(c.right.x, c.right.y); close() }) { this@drawWithContent.drawContent() }
}

// CSS grayscale(1) contrast(1.15) brightness(.95)
private val NightFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(0f)
        val s = 1.15f * .95f
        timesAssign(ColorMatrix(floatArrayOf(s, 0f, 0f, 0f, -.075f * .95f * 255f, 0f, s, 0f, 0f, -.075f * .95f * 255f, 0f, 0f, s, 0f, -.075f * .95f * 255f, 0f, 0f, 0f, 1f, 0f)))
    },
)

@Composable
private fun Pill(state: LiveState, small: Boolean, modifier: Modifier) {
    val text = when {
        state.night -> stringResource(if (small) R.string.live_pill_night_small else R.string.live_pill_night)
        else -> stringResource(if (small) R.string.live_pill_small else R.string.live_pill, state.fps)
    }
    Row(
        modifier.height(28.dp).background(Color(0xB80A0908), CircleShape).padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).background(OnVideo, CircleShape))
        Text(text, style = MaterialTheme.typography.labelMedium.merge(Tnum).copy(letterSpacing = .3.sp), color = OnVideo)
    }
}

/** Unlit lamp with its searching ring, always on the video's dark ground whatever the theme. */
@Composable
private fun Waiting(modifier: Modifier) = OccTheme(dark = true) {
    Column(modifier.padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        CameraArt(
            CameraShape.BULB, LightState.OFF, Modifier.padding(bottom = 20.dp).size(width = 112.dp, height = 140.dp),
            searching = true, viewport = Rect(60f, 10f, 180f, 160f), alignment = Alignment.Center, cord = 10f,
        )
        Text(stringResource(R.string.live_waiting), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = OnVideo, textAlign = TextAlign.Center)
        Text(stringResource(R.string.live_waiting_sub), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB3A796), textAlign = TextAlign.Center)
    }
}

@Composable
private fun LevelBar(level: Float) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(start = Dimens.margin, end = Dimens.margin, top = 12.dp).height(6.dp).background(scheme.surfaceContainerHigh, CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(level.coerceIn(0f, 1f)).background(scheme.onSurfaceVariant, CircleShape))
    }
}

/** Frame 11. Small phones drop the video area and put a 56dp lamp beside the title. */
@Composable
private fun Problem(state: LiveState, server: String, small: Boolean, a: LiveActions) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        if (!small) Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(VideoBlack), contentAlignment = Alignment.Center) {
            OccTheme(dark = true) {
                CameraArt(
                    CameraShape.BULB, LightState.OFF, Modifier.size(120.dp),
                    viewport = Rect(60f, 10f, 180f, 160f), alignment = Alignment.Center, cord = 10f,
                )
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = Dimens.margin, end = Dimens.margin, top = 28.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.live_missing_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading))
                if (small) CameraArt(
                    CameraShape.BULB, LightState.OFF, Modifier.padding(start = 12.dp).size(width = 56.dp, height = 72.dp),
                    viewport = Rect(60f, 10f, 180f, 160f), alignment = Alignment.Center, cord = 10f,
                )
            }
            val ink = SpanStyle(color = scheme.onSurface, fontWeight = FontWeight.Medium)
            val ip = state.phoneIp
            val body = buildAnnotatedString {
                val text = if (ip != null) stringResource(R.string.live_missing_body, "\u0001", "\u0002") else stringResource(R.string.live_missing_body_no_wifi, "\u0001")
                var i = 0
                while (i < text.length) {
                    when (text[i]) {
                        '\u0001' -> withStyle(ink) { append(server) }
                        '\u0002' -> withStyle(ink) { append(ip) }
                        else -> append(text[i])
                    }
                    i++
                }
            }
            Text(body, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge.merge(Tnum), color = scheme.onSurfaceVariant)
            Text(stringResource(R.string.live_missing_fix), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        BottomBar {
            GoButton(stringResource(R.string.live_reconfigure), a.onReconfigure)
            TextButton(a.onKeepWaiting, Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp)) {
                Text(stringResource(R.string.live_keep_waiting), style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
            }
        }
    }
}

/** Route wiring: lifecycle, keep-awake, mic permission and snackbar. */
@Composable
fun LiveRouteScreen(vm: LiveViewModel, cam: CameraRecord, a: LiveActions) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val deniedMsg = stringResource(R.string.live_mic_denied)
    LifecycleStartEffect(vm) {
        vm.onStart()
        onStopOrDispose { vm.onStop() }
    }
    val view = LocalView.current
    val awake = state.phase == LivePhase.LIVE
    DisposableEffect(awake) {
        view.keepScreenOn = awake
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(vm) { vm.micDenied.collect { snack.showSnackbar(deniedMsg) } }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) denied = true }
    LaunchedEffect(denied) { if (denied) { denied = false; snack.showSnackbar(deniedMsg) } }
    val live = LiveActions(
        onBack = a.onBack, onDetails = a.onDetails, onRemove = a.onRemove, onMove = vm::move, onRelease = vm::release,
        onSound = vm::setSound, onNight = vm::setNight, onLight = vm::setLight, onFlip = vm::setFlip, onMirror = vm::setMirror, onTalkGain = a.onTalkGain,
        onTalkPress = {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.talkStart(cam.talkGain)
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        },
        onTalkRelease = vm::talkStop, onReconfigure = a.onReconfigure, onKeepWaiting = vm::keepWaiting,
    )
    BoxWithConstraints(Modifier.fillMaxSize()) { LiveScreen(state, cam, live, maxHeight < 700.dp, snackbar = snack) }
}
