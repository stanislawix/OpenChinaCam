package app.openchinacam.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Values from design/DIRECTION.md "Tokens"; dark ink-3 raised to 958A7B for contrast. */
object OccInk3 {
    val dark = Color(0xFF958A7B)
    val light = Color(0xFF70675C) // doc 857B70 gave 3.4:1; darkened to pass AA
}

// surfaceDim/Bright: ground -/+ ~3% lightness (approximated, not specified as hex in the doc).
fun occDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(0xFFF5B566), onPrimary = Color(0xFF241503),
    primaryContainer = Color(0xFFF0A03C), onPrimaryContainer = Color(0xFF241503),
    inversePrimary = Color(0xFF985608),
    secondary = Color(0xFF3A3027), onSecondary = Color(0xFFF4EEE5),
    secondaryContainer = Color(0xFF3A3027), onSecondaryContainer = Color(0xFFF4EEE5),
    tertiary = Color(0xFFF5B566), onTertiary = Color(0xFF241503),
    tertiaryContainer = Color(0xFFF0A03C), onTertiaryContainer = Color(0xFF241503),
    background = Color(0xFF14110E), onBackground = Color(0xFFF4EEE5),
    surface = Color(0xFF14110E), onSurface = Color(0xFFF4EEE5),
    surfaceVariant = Color(0xFF29231D), onSurfaceVariant = Color(0xFFB3A796),
    surfaceTint = Color(0xFF14110E),
    inverseSurface = Color(0xFFF4EEE5), inverseOnSurface = Color(0xFF1B1713),
    error = Color(0xFFEE806A), onError = Color(0xFF241503),
    errorContainer = Color(0xFF3A1A12), onErrorContainer = Color(0xFFF4EEE5),
    outline = Color(0xFF5A5046), outlineVariant = Color(0xFF2E2720),
    scrim = Color(0x99000000),
    surfaceBright = Color(0xFF26211B), surfaceDim = Color(0xFF0E0C0A),
    surfaceContainerLowest = Color(0xFF14110E), surfaceContainerLow = Color(0xFF1C1814),
    surfaceContainer = Color(0xFF221D18), surfaceContainerHigh = Color(0xFF29231D),
    surfaceContainerHighest = Color(0xFF302921),
    primaryFixed = Color(0xFFF0A03C), primaryFixedDim = Color(0xFFF5B566),
    onPrimaryFixed = Color(0xFF241503), onPrimaryFixedVariant = Color(0xFF241503),
    secondaryFixed = Color(0xFF3A3027), secondaryFixedDim = Color(0xFF302921),
    onSecondaryFixed = Color(0xFFF4EEE5), onSecondaryFixedVariant = Color(0xFFB3A796),
    tertiaryFixed = Color(0xFFF0A03C), tertiaryFixedDim = Color(0xFFF5B566),
    onTertiaryFixed = Color(0xFF241503), onTertiaryFixedVariant = Color(0xFF241503),
)

fun occLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(0xFF985608), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF0A03C), onPrimaryContainer = Color(0xFF241503),
    inversePrimary = Color(0xFFF5B566),
    secondary = Color(0xFFE3DDD4), onSecondary = Color(0xFF1B1713),
    secondaryContainer = Color(0xFFE3DDD4), onSecondaryContainer = Color(0xFF1B1713),
    tertiary = Color(0xFF985608), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF0A03C), onTertiaryContainer = Color(0xFF241503),
    background = Color(0xFFECE9E4), onBackground = Color(0xFF1B1713),
    surface = Color(0xFFECE9E4), onSurface = Color(0xFF1B1713),
    surfaceVariant = Color(0xFFE6E2DC), onSurfaceVariant = Color(0xFF5C534A),
    surfaceTint = Color(0xFFECE9E4),
    inverseSurface = Color(0xFF2A241E), inverseOnSurface = Color(0xFFF4EEE5),
    error = Color(0xFFB43C25), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF8DDD5), onErrorContainer = Color(0xFF1B1713),
    outline = Color(0xFF9A9086), outlineVariant = Color(0xFFD3CDC4),
    scrim = Color(0x66000000),
    surfaceBright = Color(0xFFF6F4F1), surfaceDim = Color(0xFFE0DDD8),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF6F4F1),
    surfaceContainer = Color(0xFFF1EEEA), surfaceContainerHigh = Color(0xFFE6E2DC),
    surfaceContainerHighest = Color(0xFFDEDAD3),
    primaryFixed = Color(0xFFF0A03C), primaryFixedDim = Color(0xFFF5B566),
    onPrimaryFixed = Color(0xFF241503), onPrimaryFixedVariant = Color(0xFF241503),
    secondaryFixed = Color(0xFFE3DDD4), secondaryFixedDim = Color(0xFFDEDAD3),
    onSecondaryFixed = Color(0xFF1B1713), onSecondaryFixedVariant = Color(0xFF5C534A),
    tertiaryFixed = Color(0xFFF0A03C), tertiaryFixedDim = Color(0xFFF5B566),
    onTertiaryFixed = Color(0xFF241503), onTertiaryFixedVariant = Color(0xFF241503),
)
