package app.openchinacam.ui.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.ui.theme.OccTokens

internal fun Dir.icon() = when (this) {
    Dir.UP -> R.drawable.sym_keyboard_arrow_up
    Dir.DOWN -> R.drawable.sym_keyboard_arrow_down
    Dir.LEFT -> R.drawable.sym_keyboard_arrow_left
    Dir.RIGHT -> R.drawable.sym_keyboard_arrow_right
}

private fun Dir.label() = when (this) {
    Dir.UP -> R.string.live_move_up
    Dir.DOWN -> R.string.live_move_down
    Dir.LEFT -> R.string.live_move_left
    Dir.RIGHT -> R.string.live_move_right
}

/** 156dp dashed ring, four 48dp chevron targets and a decorative lens hub (no recentre op is known). */
@Composable
fun PtzPad(enabled: Boolean, onMove: (Dir) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (enabled) scheme.onSurfaceVariant else OccTokens.ink3
    val ringColor = OccTokens.ink3
    val move by rememberUpdatedState(onMove)
    val release by rememberUpdatedState(onRelease)
    Box(modifier.size(156.dp)) {
        Canvas(Modifier.size(156.dp)) {
            val w = 2.5.dp.toPx()
            drawCircle(
                ringColor, radius = (size.width / 2) - 4.dp.toPx() - w / 2, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))),
            )
        }
        Hub(enabled, Modifier.align(Alignment.Center))
        @Composable fun key(d: Dir, al: Alignment) = Box(
            Modifier.align(al).size(48.dp).pointerInput(enabled, d) {
                if (enabled) detectTapGestures(onPress = { move(d); try { tryAwaitRelease() } finally { release() } })
            },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(d.icon()), stringResource(d.label()), Modifier.size(30.dp), tint = tint) }
        key(Dir.UP, Alignment.TopCenter); key(Dir.DOWN, Alignment.BottomCenter)
        key(Dir.LEFT, Alignment.CenterStart); key(Dir.RIGHT, Alignment.CenterEnd)
    }
}

@Composable
private fun Hub(enabled: Boolean, modifier: Modifier) {
    val light = MaterialTheme.colorScheme.surface.luminance() >= 0.5f
    Box(modifier.size(56.dp).background(if (light) Color(0xFF3A322B) else Color(0xFFF7F2EA), CircleShape), contentAlignment = Alignment.Center) {
        val dot = if (enabled) Color(0xFF8A7F70) else Color(0xFF3A322A)
        Canvas(Modifier.size(30.dp)) {
            // CSS radial-gradient(circle at 62% 38%, dot 0 4px, #2C2620 5px 9px, #1B1714 10px), farthest-corner = 26.3px
            val r = 26.3.dp.toPx()
            fun st(dp: Float) = dp.dp.toPx() / r
            drawCircle(
                Brush.radialGradient(
                    0f to dot, st(4f) to dot, st(5f) to Color(0xFF2C2620), st(9f) to Color(0xFF2C2620), st(10f) to Color(0xFF1B1714), 1f to Color(0xFF1B1714),
                    center = Offset(size.width * .62f, size.height * .38f), radius = r,
                ),
            )
        }
    }
}

/** 40dp translucent arrow floating on the video (small phones). */
@Composable
fun EdgeArrow(dir: Dir, enabled: Boolean, onMove: (Dir) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
    val move by rememberUpdatedState(onMove)
    val release by rememberUpdatedState(onRelease)
    // 48dp touch target around the 40dp visual.
    Box(
        modifier.size(48.dp).pointerInput(enabled, dir) {
            if (enabled) detectTapGestures(onPress = { move(dir); try { tryAwaitRelease() } finally { release() } })
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).background(Color(0x8C0A0908), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(dir.icon()), stringResource(dir.label()), Modifier.size(28.dp), tint = Color(0xFFF4EEE5))
        }
    }
}
