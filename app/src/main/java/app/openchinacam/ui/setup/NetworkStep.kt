package app.openchinacam.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.driver.CameraShape
import app.openchinacam.platform.NearbyNetwork
import app.openchinacam.platform.Security
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.theme.Dimens

/** Header with the small hanging lamp (hidden on short screens), shared by NETWORK and SERVER. */
@Composable
internal fun StepHeadWithLamp(title: String, sub: String?, panDeg: Float, small: Boolean) {
    Row(Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 20.dp), verticalAlignment = Alignment.Top) {
        StepHead(title, sub, Modifier.weight(1f).padding(top = if (small) 0.dp else 8.dp, bottom = if (sub != null) 16.dp else 0.dp))
        if (!small) {
            CameraArt(
                CameraShape.BULB, LightState.OFF, Modifier.padding(start = 8.dp).width(84.dp).height(104.dp).clipToBounds(),
                panDeg = panDeg, viewport = Rect(60f, -10f, 180f, 150f), alignment = Alignment.TopCenter,
            )
        }
    }
}

@Composable
internal fun signalText(n: NearbyNetwork) = stringResource(
    when {
        n.levelDbm >= -55 -> R.string.signal_great
        n.levelDbm >= -70 -> R.string.signal_good
        else -> R.string.signal_weak
    },
)

@Composable
internal fun ColumnScope.NetworkStep(state: SetupState, a: SetupActions, small: Boolean) {
    StepScroll {
        Column {
            StepHeadWithLamp(stringResource(R.string.net_title), stringResource(R.string.net_sub), -14f, small)
            Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 20.dp)) {
                if (state.targets.isEmpty() && state.scan != null) {
                    Text(
                        stringResource(R.string.net_none), Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.targets.forEach { t ->
                    val sel = t == state.selectedTarget
                    val sub = when {
                        !t.is24GHz -> stringResource(R.string.net_5ghz)
                        t.security == Security.ENTERPRISE -> stringResource(R.string.net_enterprise)
                        t.security == Security.WPA3_ONLY -> stringResource(R.string.net_wpa3)
                        !t.targetSelectable -> stringResource(R.string.net_other)
                        else -> stringResource(R.string.net_ok, signalText(t))
                    }
                    RadioRow(sel, t.targetSelectable, small, { a.selectTarget(t) }, t.ssid, sub) {
                        if (sel && t.security == Security.WPA2_WPA3) Text(
                            stringResource(R.string.net_transition_warn), Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                        )
                        if (sel) PasswordField(state, a)
                    }
                }
            }
        }
    }
    BottomBar { GoButton(stringResource(R.string.go_next), a.next, enabled = state.selectedTarget != null) }
}

@Composable
private fun PasswordField(state: SetupState, a: SetupActions) {
    var shown by rememberSaveable { mutableStateOf(false) }
    val s = MaterialTheme.colorScheme
    val err = errorText(state.inputError)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    OutlinedTextField(
        state.password, a.setPassword, Modifier.fillMaxWidth().padding(top = 6.dp).focusRequester(focus),
        label = { Text(stringResource(R.string.password_for, state.selectedTarget?.ssid.orEmpty())) },
        singleLine = true, isError = err != null,
        supportingText = err?.let { { Text(it) } },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { a.next() }),
        trailingIcon = {
            IconButton({ shown = !shown }) {
                Icon(
                    painterResource(if (shown) R.drawable.sym_visibility_off else R.drawable.sym_visibility),
                    stringResource(if (shown) R.string.hide_password else R.string.show_password),
                )
            }
        },
        shape = RoundedCornerShape(12.dp), textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = s.onSurface, unfocusedBorderColor = s.outline, focusedLabelColor = s.onSurface,
            unfocusedLabelColor = s.onSurfaceVariant, cursorColor = s.onSurface,
        ),
    )
}
