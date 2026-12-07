package app.openchinacam.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/** No dynamic colour: the lamp's tungsten is the identity. */
@Composable
fun OccTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOccTokens provides remember(dark) { OccTokensValues(dark) }) {
        MaterialTheme(
            colorScheme = if (dark) occDarkScheme() else occLightScheme(),
            typography = OccTypography,
            shapes = OccShapes,
            content = content,
        )
    }
}
