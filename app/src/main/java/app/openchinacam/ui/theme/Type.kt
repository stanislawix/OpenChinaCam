package app.openchinacam.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.openchinacam.R

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun flex(weight: Int, width: Float) = FontFamily(
    Font(
        R.font.roboto_flex,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
    ),
)

private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
// Without this Compose's default trims the first line, so 16/24 text measures 19dp instead of the CSS line box.
private val keep = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun style(
    size: Int, line: Int, weight: Int, width: Float, tracking: TextUnit, trimmed: Boolean = false,
) = TextStyle(
    fontFamily = flex(weight, width),
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking,
    lineHeightStyle = if (trimmed) trim else keep,
)

private val display = style(52, 52, 800, 125f, (-1.56).sp, trimmed = true)
private val headline = style(30, 34, 800, 120f, (-0.45).sp, trimmed = true)
private val title = style(20, 26, 700, 112f, (-0.1).sp)
private val body = style(16, 24, 400, 100f, 0.sp)
private val secondary = style(14, 20, 400, 100f, 0.sp)
private val label = style(12, 16, 600, 100f, 0.48.sp)
private val button = style(16, 20, 700, 112f, 0.sp)

val OccTypography = Typography(
    displayLarge = display, displayMedium = display, displaySmall = headline,
    headlineLarge = display, headlineMedium = headline, headlineSmall = headline,
    titleLarge = title, titleMedium = title, titleSmall = secondary,
    bodyLarge = body, bodyMedium = secondary, bodySmall = secondary,
    labelLarge = button, labelMedium = label, labelSmall = label,
)
