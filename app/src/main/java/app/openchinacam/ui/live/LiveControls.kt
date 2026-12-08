package app.openchinacam.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.ui.theme.OccTokens

/** Sound / Noc / Światło. Disabled (waiting) controls look off at 38%. */
@Composable
fun CameraToggles(state: LiveState, enabled: Boolean, small: Boolean, a: LiveActions, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Toggle(R.drawable.sym_volume_up, R.drawable.sym_volume_up, R.string.live_sound, state.sound, enabled, small, false, a.onSound, Modifier.weight(1f))
        Toggle(R.drawable.sym_bedtime, R.drawable.sym_bedtime_fill, R.string.live_night, state.night, enabled, small, false, a.onNight, Modifier.weight(1f))
        Toggle(R.drawable.sym_lightbulb, R.drawable.sym_lightbulb_fill, R.string.live_light, state.light, enabled, small, true, a.onLight, Modifier.weight(1f))
    }
}

@Composable
private fun Toggle(
    icon: Int, iconOn: Int, label: Int, on: Boolean, enabled: Boolean, small: Boolean, amber: Boolean,
    onChange: (Boolean) -> Unit, modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.surface.luminance() >= 0.5f
    val lit = on && enabled
    val circle = when {
        !lit -> Color.Transparent
        amber -> scheme.primaryContainer
        light -> Color(0xFFD9D1C5)
        else -> Color(0xFF3F352C)
    }
    val fg = when {
        !enabled -> OccTokens.ink3
        lit && amber -> scheme.onPrimaryContainer
        lit -> scheme.onSurface
        else -> scheme.onSurfaceVariant
    }
    val d = if (small) 48.dp else 64.dp
    Column(
        modifier.toggleable(on, enabled, Role.Switch, onValueChange = onChange), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(d).alpha(if (enabled) 1f else .38f).background(circle, CircleShape).then(if (lit) Modifier else Modifier.border(1.dp, OccTokens.ink3, CircleShape)),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(if (lit) iconOn else icon), null, tint = fg) }
        Text(
            stringResource(label), Modifier.alpha(if (enabled) 1f else .38f), style = MaterialTheme.typography.bodyMedium,
            color = if (!enabled) OccTokens.ink3 else if (lit) scheme.onSurface else scheme.onSurfaceVariant,
            fontWeight = if (lit) FontWeight.SemiBold else null,
        )
    }
}

/** 56dp hold-to-talk pill; pressed uses the inverse colours. [onPress] runs on press, [onRelease] on release or cancel. */
@Composable
fun TalkButton(talking: Boolean, enabled: Boolean, onPress: () -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val bg = when { talking -> scheme.onSurface; enabled -> scheme.secondaryContainer; else -> Color.Transparent }
    val fg = when { talking -> scheme.surface; enabled -> scheme.onSurface; else -> OccTokens.ink3 }
    Row(
        modifier.fillMaxWidth().height(56.dp).background(bg, CircleShape)
            .then(if (!enabled && !talking) Modifier.border(1.dp, scheme.outlineVariant, CircleShape) else Modifier)
            .pointerInput(enabled) {
                if (enabled) detectTapGestures(onPress = { press(); try { tryAwaitRelease() } finally { release() } })
            },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(if (talking) R.drawable.sym_mic_fill else R.drawable.sym_mic), null, tint = fg)
        Text(
            stringResource(if (talking) R.string.live_talking else R.string.live_talk), Modifier.padding(start = 10.dp),
            style = MaterialTheme.typography.labelLarge, color = fg,
        )
    }
}
