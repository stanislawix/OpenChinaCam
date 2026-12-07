package app.openchinacam.ui.art

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.openchinacam.driver.CameraShape
import app.openchinacam.ui.theme.OccTheme
import app.openchinacam.ui.theme.OccTokens
import kotlin.math.atan2

enum class LightState { OFF, HALF, ON }

private class Palette(
    val mount: Color, val neck: Color, val collar: Color, val body: Color, val outline: Color?,
    val glow: Float, val cone: Float,
)

private val DarkPalette = Palette(Color(0xFF4A4037), Color(0xFFD9D2C6), Color(0xFFECE6DC), Color(0xFFF7F2EA), null, 1f, 1f)
private val LightPalette = Palette(Color(0xFF3A322B), Color(0xFFA99D8C), Color(0xFFB9AD9C), Color.White, Color(0xFFBDB2A3), .35f, .75f)
private val Lens = Color(0xFF1B1714)
private val LensInner = Color(0xFF2C2620)
private val Led = Color(0xFF8A7E71)
private val Tungsten2 = Color(0xFFC97A2A)

/** One hand, five cameras: port of lamp() in design/mockup.html (240x300 units, top-centre aligned). */
@Composable
fun CameraArt(
    shape: CameraShape,
    light: LightState,
    modifier: Modifier = Modifier,
    panDeg: Float = 0f,
    searching: Boolean = false,
    mono: Color? = null,
    viewport: Rect = Rect(0f, 0f, 240f, 300f),
    alignment: Alignment = Alignment.TopCenter,
    cord: Float? = null,
    spill: Float = 0f,
    cut: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val p = if (scheme.surface.luminance() < 0.5f) DarkPalette else LightPalette
    val amber = OccTokens.coneAmber
    val ring = scheme.onSurfaceVariant
    val cutColor = cut ?: scheme.surface
    Canvas(modifier) {
        val (s, tr) = artTransform(size, viewport, alignment, layoutDirection)
        val k = if (mono != null) 0f else when (light) { LightState.OFF -> 0f; LightState.HALF -> .45f; LightState.ON -> 1f }
        val dot = when (light) { LightState.ON -> amber; LightState.HALF -> Color(0xFFB57A2E); LightState.OFF -> Color(0xFF3A322A) }
        withTransform({ translate(tr.x, tr.y); scale(s, s, Offset.Zero) }) {
            drawLamp(shape, p, mono, cutColor, dot, k, panDeg * .55f, viewport, cord, spill, amber, ring, searching)
        }
    }
}

private fun DrawScope.drawLamp(
    shape: CameraShape, p: Palette, mono: Color?, cut: Color, dot: Color, k: Float, lx: Float,
    viewport: Rect, cord: Float?, spill: Float, amber: Color, ring: Color, searching: Boolean,
) {
    fun c(x: Color) = mono ?: x
    val m = c(p.mount); val n = c(p.neck); val col = c(p.collar); val b = c(p.body)
    val outline = if (mono == null) p.outline else null
    val lensC = mono?.let { cut } ?: Lens
    fun lens(x: Float, y: Float, r: Float) {
        drawCircle(lensC, r, Offset(x, y))
        if (mono == null) {
            drawCircle(LensInner, r * .58f, Offset(x, y))
            drawCircle(dot, r * .22f, Offset(x + r * .21f, y - r * .21f))
        }
    }
    fun rr(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, line: Boolean = false) {
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))
        if (line && outline != null) drawRoundRect(outline, Offset(x, y), Size(w, h), CornerRadius(r), style = Stroke(1.5f))
    }
    fun disc(cx: Float, cy: Float, r: Float, color: Color) {
        drawCircle(color, r, Offset(cx, cy))
        if (outline != null) drawCircle(outline, r, Offset(cx, cy), style = Stroke(1.5f))
    }
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, round: Boolean = false) =
        drawLine(m, Offset(x1, y1), Offset(x2, y2), w, if (round) StrokeCap.Round else StrokeCap.Butt)
    fun poly(color: Color, vararg pts: Float) = drawPath(Path().apply {
        moveTo(pts[0], pts[1]); for (i in 2 until pts.size step 2) lineTo(pts[i], pts[i + 1]); close()
    }, color)

    var ax = 120f; var ay = 122f; var tilt: Float? = 0f; var top: Float? = 24f
    var rc = Triple(120f, 114f, 42f)
    when (shape) {
        CameraShape.BULB -> { ax = 120 + lx; tilt = deg(3 * lx) }
        CameraShape.DOME -> { ax = 120 + lx * .6f; ay = 100f; tilt = deg(2 * lx); top = 64f; rc = Triple(120f, 92f, 46f) }
        CameraShape.PTZ -> { ax = 120 + lx; ay = 112f; tilt = deg(3 * lx); rc = Triple(120f, 96f, 50f) }
        CameraShape.BULLET -> { ax = 176f; ay = 118f; tilt = 78f; top = null; rc = Triple(128f, 104f, 58f) }
        CameraShape.CUBE -> { ax = 120f; ay = 96f; tilt = null; top = null; rc = Triple(120f, 96f, 48f) }
    }

    // glow, then cone (fading out before its base: no hard edge)
    if (k > 0f) {
        drawRect(
            Brush.radialGradient(
                0f to amber.copy(alpha = .55f * k * p.glow), .42f to Tungsten2.copy(alpha = .2f * k * p.glow),
                1f to Tungsten2.copy(alpha = 0f), center = Offset(ax, ay), radius = 190f,
            ),
            Offset(-3000f, -3000f), Size(6000f, 6000f),
        )
        if (tilt != null) {
            val cs = cone(Offset(ax, ay), tilt, coneLength(viewport.bottom, spill, ay, tilt))
            val u = (cs.right - cs.left)
            val perp = u / u.getDistance()
            drawPath(
                Path().apply {
                    moveTo(ax - perp.x * 6, ay - perp.y * 6); lineTo(cs.left.x, cs.left.y)
                    lineTo(cs.right.x, cs.right.y); lineTo(ax + perp.x * 6, ay + perp.y * 6); close()
                },
                Brush.linearGradient(
                    0f to amber.copy(alpha = .5f * k * p.cone), .55f to amber.copy(alpha = .16f * k * p.cone),
                    .9f to amber.copy(alpha = 0f), start = Offset(ax, ay), end = cs.baseCenter,
                ),
            )
        }
    }
    if (top != null) {
        val y0 = cord ?: (viewport.top - 400f)
        val brush: Brush = if (cord == null) SolidColor(m) else Brush.verticalGradient(0f to m.copy(alpha = 0f), 1f to m, startY = y0, endY = y0 + 16f)
        drawLine(brush, Offset(120f, y0), Offset(120f, top), 2f)
    }
    when (shape) {
        CameraShape.BULB -> {
            rr(100f, 24f, 40f, 10f, 3f, m); line(120f, 34f, 120f, 52f, 3f)
            poly(n, 104f, 52f, 136f, 52f, 136f, 64f, 104f, 64f)
            poly(col, 98f, 64f, 142f, 64f, 148f, 84f, 92f, 84f)
            disc(120f, 114f, 34f, b); lens(ax, 122f, 19f)
            if (mono == null) drawCircle(Led, 2.2f, Offset(105 + lx * .5f, 99f))
        }
        CameraShape.DOME -> {
            rr(82f, 64f, 76f, 12f, 4f, m)
            val d = Path().apply { moveTo(86f, 76f); arcTo(Rect(86f, 38f, 154f, 114f), 180f, -180f, false); close() }
            drawPath(d, b); if (outline != null) drawPath(d, outline, style = Stroke(1.5f))
            lens(ax, 100f, 14f)
        }
        CameraShape.PTZ -> {
            rr(100f, 24f, 40f, 10f, 3f, m); line(120f, 34f, 120f, 44f, 3f)
            line(96f, 52f, 82f, 12f, 3.5f, true); line(144f, 52f, 158f, 12f, 3.5f, true)
            rr(86f, 42f, 68f, 30f, 11f, col, true)
            drawRect(n, Offset(111f, 72f), Size(18f, 10f))
            disc(120f, 108f, 28f, b); lens(ax, 112f, 15f)
        }
        CameraShape.BULLET -> {
            rr(44f, 70f, 12f, 52f, 5f, m)
            line(56f, 96f, 84f, 102f, 8f, true)
            rotate(12f, Offset(84f, 100f)) {
                rr(80f, 76f, 104f, 10f, 5f, col)
                rr(84f, 84f, 96f, 40f, 18f, b, true)
                drawOval(lensC, Offset(169f, 85f), Size(22f, 38f))
                if (mono == null) {
                    drawOval(LensInner, Offset(176f, 94f), Size(10f, 20f))
                    drawCircle(dot, 3.4f, Offset(182f, 99f))
                }
            }
        }
        CameraShape.CUBE -> {
            drawOval(m, Offset(92f, 147f), Size(56f, 10f))
            rr(113f, 126f, 14f, 24f, 4f, n)
            rr(84f, 60f, 72f, 70f, 18f, b, true); lens(120f, 96f, 18f)
            if (mono == null) drawCircle(Led, 2.2f, Offset(142f, 72f))
        }
    }
    if (searching) {
        drawCircle(
            ring, rc.third, Offset(rc.first, rc.second),
            style = Stroke(2.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 7f))),
        )
    }
}

private fun deg(y: Float) = Math.toDegrees(atan2(y, 168f).toDouble()).toFloat()

@Composable
private fun PreviewGrid(dark: Boolean, light: LightState) = OccTheme(dark) {
    Row(Modifier.background(MaterialTheme.colorScheme.surface).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraShape.entries.forEach { CameraArt(it, light, Modifier.size(120.dp, 150.dp), spill = 0f) }
    }
}

@Preview(widthDp = 680, heightDp = 170) @Composable private fun DarkOff() = PreviewGrid(true, LightState.OFF)
@Preview(widthDp = 680, heightDp = 170) @Composable private fun DarkOn() = PreviewGrid(true, LightState.ON)
@Preview(widthDp = 680, heightDp = 170) @Composable private fun LightOff() = PreviewGrid(false, LightState.OFF)
@Preview(widthDp = 680, heightDp = 170) @Composable private fun LightOn() = PreviewGrid(false, LightState.ON)

@Preview(widthDp = 400, heightDp = 100)
@Composable
private fun MonoRow() = OccTheme(true) {
    Row(Modifier.background(MaterialTheme.colorScheme.surface).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraShape.entries.forEach {
            CameraArt(it, LightState.OFF, Modifier.size(44.dp, 56.dp), mono = MaterialTheme.colorScheme.onSurfaceVariant,
                viewport = Rect(64f, 30f, 176f, 160f), alignment = Alignment.Center, cord = 30f)
        }
    }
}

@Preview(widthDp = 240, heightDp = 300)
@Composable
private fun BulbPanHalf() = OccTheme(true) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        CameraArt(CameraShape.BULB, LightState.HALF, Modifier.fillMaxSize(), panDeg = -32f, searching = true, )
    }
}

@Preview(widthDp = 411, heightDp = 300)
@Composable
private fun HeroBulb() = OccTheme(true) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        CameraArt(CameraShape.BULB, LightState.ON, Modifier.fillMaxSize(), viewport = Rect(0f, -30f, 270f, 270f),
            alignment = Alignment.TopEnd, cord = 10f, spill = 100f)
    }
}

@Preview(widthDp = 200, heightDp = 300)
@Composable
private fun DetailPtz() = OccTheme(true) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        CameraArt(CameraShape.PTZ, LightState.ON, Modifier.fillMaxSize(), viewport = Rect(40f, 0f, 200f, 240f),
            alignment = Alignment.TopCenter, cord = -6f)
    }
}
