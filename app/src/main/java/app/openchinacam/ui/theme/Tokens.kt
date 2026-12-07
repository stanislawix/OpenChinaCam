package app.openchinacam.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object Dimens {
    val margin = 24.dp
}

class OccTokensValues(private val dark: Boolean) {
    val ink3: Color get() = if (dark) OccInk3.dark else OccInk3.light
    val coneAmber = Color(0xFFF0A03C)
}

val LocalOccTokens = compositionLocalOf { OccTokensValues(dark = true) }

object OccTokens {
    val ink3: Color @Composable @ReadOnlyComposable get() = LocalOccTokens.current.ink3
    val coneAmber: Color = Color(0xFFF0A03C)
}
