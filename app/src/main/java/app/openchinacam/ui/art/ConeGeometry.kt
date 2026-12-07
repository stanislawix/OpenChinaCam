package app.openchinacam.ui.art

import androidx.compose.ui.geometry.Offset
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
