package app.openchinacam.ui.setup

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.driver.CameraShape
import app.openchinacam.driver.FailureReason
import app.openchinacam.driver.SetupResult
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.cameras.Tnum
import app.openchinacam.ui.theme.Dimens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Phase { SENDING, REPLY, FAILED, READY }

/**
 * What the lamp shows. [cone] is the amber light's alpha; [frozen] pins one light level (screenshots).
 * Pan is applied by the lamp only for BULB and PTZ, the shapes that really turn.
 */
class Signature(val pan: Float, val cone: Float, val phase: Phase, val frozen: LightState? = null)

private fun View.haptic(ok: Boolean) {
    val c = when {
        Build.VERSION.SDK_INT < 30 -> HapticFeedbackConstants.LONG_PRESS
        ok -> HapticFeedbackConstants.CONFIRM
        else -> HapticFeedbackConstants.REJECT
    }
    performHapticFeedback(c)
}

private fun View.reducedMotion() =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private val turns = spring<Float>(0.7f, Spring.StiffnessLow)

private fun turns(shape: CameraShape) = shape == CameraShape.BULB || shape == CameraShape.PTZ

@Composable
fun rememberSignature(state: SetupState): Signature {
    val view = LocalView.current
    val pan = remember { Animatable(0f) }
    val cone = remember { Animatable(0f) }
    var finished by remember { mutableStateOf(false) }
    val done = state.step == Step.DONE
    val failed = state.step == Step.SEND && state.result is SetupResult.Failure
    val shape = state.shape

    LaunchedEffect(done) {
        if (!done) return@LaunchedEffect
        view.haptic(true)
        if (view.reducedMotion()) {
            cone.animateTo(1f, tween(150))
        } else coroutineScope {
            launch { delay(200); cone.animateTo(1f, spring(1f, Spring.StiffnessHigh)) }
            if (turns(shape)) {
                pan.animateTo(-25f, turns); pan.animateTo(25f, turns); pan.animateTo(0f, turns)
            }
        }
        finished = true
    }
    LaunchedEffect(failed) {
        if (!failed) return@LaunchedEffect
        view.haptic(false)
        if (!view.reducedMotion() && turns(shape)) {
            // One 3-step shake: left, right, back to rest.
            for (t in listOf(-6f, 6f, 0f)) pan.animateTo(t, tween(90))
        }
    }
    return Signature(
        pan.value, cone.value,
        when {
            done && finished -> Phase.READY
            done -> Phase.REPLY
            failed -> Phase.FAILED
            else -> Phase.SENDING
        },
    )
}

@Composable
private fun Lamp(shape: CameraShape, sig: Signature, modifier: Modifier) {
    val pan = if (turns(shape)) sig.pan else 0f
    val view = Rect(0f, 0f, 240f, 260f)
    val searching = sig.phase == Phase.SENDING
    fun art(light: LightState, m: Modifier) = @Composable {
        CameraArt(shape, light, m, panDeg = pan, searching = searching, viewport = view, alignment = Alignment.Center, cord = 12f)
    }
    Box(modifier) {
        when {
            sig.frozen != null -> art(sig.frozen, Modifier.fillMaxSize())()
            sig.cone <= 0f -> art(LightState.OFF, Modifier.fillMaxSize())()
            sig.cone >= 1f -> art(LightState.ON, Modifier.fillMaxSize())()
            else -> {
                art(LightState.OFF, Modifier.fillMaxSize())()
                art(LightState.ON, Modifier.fillMaxSize().graphicsLayer { alpha = sig.cone })()
            }
        }
    }
}

@Composable
internal fun ColumnScope.SendDoneStep(state: SetupState, a: SetupActions, sig: Signature) {
    val s = MaterialTheme.colorScheme
    val ap = state.selectedAp
    val shape = if (state.step == Step.DONE) state.shape else (ap?.family?.defaultShape ?: CameraShape.BULB)
    val uid = (state.result as? SetupResult.Accepted)?.uid.orEmpty()
    val server = state.server?.toString().orEmpty()
    val netName = state.selectedTarget?.ssid.orEmpty()
    Lamp(shape, sig, Modifier.weight(1f).fillMaxWidth())
    Column(Modifier.padding(horizontal = Dimens.margin)) {
        when (sig.phase) {
            Phase.READY -> {
                Text(stringResource(R.string.done_title), style = MaterialTheme.typography.headlineMedium)
                Text(
                    stringResource(R.string.done_sub, uid, netName, server), Modifier.padding(top = 10.dp, bottom = 16.dp), // the field's floating label adds 8dp above its border
                    style = MaterialTheme.typography.bodyLarge.merge(Tnum), color = s.onSurfaceVariant,
                )
                DoneForm(state, a, uid)
                if (state.saveFailed) Text(
                    stringResource(R.string.save_failed), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = s.error,
                )
            }
            Phase.REPLY -> Head(R.string.reply_title, stringResource(R.string.reply_sub, uid))
            Phase.FAILED -> {
                val r = state.result as SetupResult.Failure
                Text(
                    stringResource(if (state.notACamera) R.string.fail_not_camera_title else R.string.fail_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    stringResource(failText(state.notACamera, r.reason)), Modifier.padding(top = 10.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodyLarge, color = s.onSurfaceVariant,
                )
            }
            Phase.SENDING -> Head(R.string.sending_title, stringResource(R.string.sending_sub, ap?.ssid.orEmpty(), netName, server))
        }
    }
    when (sig.phase) {
        Phase.READY -> BottomBar { GoButton(stringResource(R.string.save), a.close) }
        Phase.FAILED -> BottomBar {
            val r = state.result as SetupResult.Failure
            // Resending the same data cannot help for these two: send the user to the step that can.
            when {
                state.notACamera -> GoButton(stringResource(R.string.pick_other_camera), a.changeCamera)
                r.reason == FailureReason.INVALID_REQUEST -> GoButton(stringResource(R.string.fix_data), a.fixData)
                else -> GoButton(stringResource(R.string.retry), a.retry)
            }
            TextButton(a.back, Modifier.fillMaxWidth().height(48.dp)) {
                Text(stringResource(R.string.back_to_settings), style = MaterialTheme.typography.labelLarge, color = s.onSurface)
            }
        }
        else -> Box(Modifier.navigationBarsPadding().height(84.dp)) // same height as the button bar: no jump
    }
}

@Composable
private fun Head(title: Int, sub: String) {
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
    Text(
        sub, Modifier.padding(top = 10.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodyLarge.merge(Tnum), color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun failText(notCamera: Boolean, r: FailureReason) = when {
    notCamera -> R.string.fail_not_camera
    r == FailureReason.NO_CONNECTION -> R.string.fail_no_connection
    r == FailureReason.NO_REPLY -> R.string.fail_no_reply
    r == FailureReason.BAD_REPLY -> R.string.fail_bad_reply
    else -> R.string.fail_invalid
}
