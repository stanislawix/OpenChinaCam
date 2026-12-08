package app.openchinacam.ui.live

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.data.TALK_GAINS
import app.openchinacam.ui.theme.Dimens

/** Per-camera picture and sound settings. Flips live in the camera; the gain lives in this phone's camera list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveSettingsSheet(state: LiveState, talkGain: Int, a: LiveActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.margin).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text(stringResource(R.string.live_settings), style = MaterialTheme.typography.titleLarge)
            SwitchRow(stringResource(R.string.live_flip), state.flip, a.onFlip)
            SwitchRow(stringResource(R.string.live_mirror), state.mirror, a.onMirror)
            Text(stringResource(R.string.live_talk_gain), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.live_talk_gain_sub), Modifier.padding(top = 2.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val labels = stringArrayResource(R.array.live_talk_gains)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TALK_GAINS.forEachIndexed { i, g ->
                    SegmentedButton(
                        selected = g == talkGain, onClick = { a.onTalkGain(g) },
                        shape = SegmentedButtonDefaults.itemShape(i, TALK_GAINS.size),
                        // No check mark and tight padding: otherwise "Średnie" is cut on a 411dp phone; the fill shows the choice.
                        icon = {}, contentPadding = PaddingValues(horizontal = 4.dp),
                    ) { Text(labels[i], maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(on, null)
    }
}
