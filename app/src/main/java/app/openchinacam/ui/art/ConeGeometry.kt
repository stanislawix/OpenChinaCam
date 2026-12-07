package app.openchinacam.ui.art

import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

data class ConeShape(val apex: Offset, val left: Offset, val right: Offset, val baseCenter: Offset)

/** Cone of light from [apex], axis tilted [tiltDeg] from straight down (toward +x), [length] long. */
fun cone(apex: Offset, tiltDeg: Float, length: Float, halfAngleDeg: Float = 28f): ConeShape {
    val t = Math.toRadians(tiltDeg.toDouble())
    val base = Offset(apex.x + (sin(t) * length).toFloat(), apex.y + (cos(t) * length).toFloat())
    val spread = (tan(Math.toRadians(halfAngleDeg.toDouble())) * length).toFloat()
    val perp = Offset(cos(t).toFloat(), -sin(t).toFloat())
    return ConeShape(apex, base - perp * spread, base + perp * spread, base)
}

/** Scale and translation that fit [viewport] (lamp units) into [canvas], placed by [alignment] (SVG preserveAspectRatio meet). */
fun artTransform(canvas: Size, viewport: Rect, alignment: Alignment, layoutDirection: LayoutDirection): Pair<Float, Offset> {
    val s = minOf(canvas.width / viewport.width, canvas.height / viewport.height)
    // Alignment works in Int: use 1/1000 px so fractional placement survives.
    fun m(v: Float) = Math.round(v * 1000f)
    val o = alignment.align(IntSize(m(viewport.width * s), m(viewport.height * s)), IntSize(m(canvas.width), m(canvas.height)), layoutDirection)
    return s to Offset(o.x / 1000f - viewport.left * s, o.y / 1000f - viewport.top * s)
}

/** Cone length as in lamp(): down to the viewport bottom plus [spill], capped at 420. */
fun coneLength(viewportBottom: Float, spill: Float, apexY: Float, tiltDeg: Float): Float =
    minOf((viewportBottom + spill - apexY) / cos(Math.toRadians(tiltDeg.toDouble())).toFloat(), 420f)
