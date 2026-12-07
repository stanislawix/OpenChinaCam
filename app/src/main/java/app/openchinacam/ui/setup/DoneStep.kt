package app.openchinacam.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.driver.CameraShape
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.cameras.shapeLabel

@Composable
internal fun DoneForm(state: SetupState, a: SetupActions, uid: String) {
    val s = MaterialTheme.colorScheme
    OutlinedTextField(
        state.name, a.setName, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.name_label)) },
        placeholder = { Text(stringResource(R.string.camera_default_name, uid.takeLast(4))) },
        singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { a.close() }),
        shape = RoundedCornerShape(12.dp), textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = s.onSurface, unfocusedBorderColor = s.outline, focusedLabelColor = s.onSurface,
            unfocusedLabelColor = s.onSurfaceVariant, cursorColor = s.onSurface,
        ),
    )
    Text(stringResource(R.string.type_label), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraShape.entries.forEach { shape ->
            val sel = shape == state.shape
            val label = shapeLabel(shape)
            Box(
                Modifier.weight(1f).height(64.dp)
                    .background(if (sel) s.secondaryContainer else Color.Transparent, RoundedCornerShape(16.dp))
                    .selectable(sel, role = Role.RadioButton, onClick = { a.setShape(shape) })
                    .semantics { contentDescription = label }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                CameraArt(
                    shape, LightState.OFF, Modifier.fillMaxSize(),
                    mono = if (sel) s.onSurface else s.onSurfaceVariant,
                    viewport = Rect(60f, 24f, 180f, 160f), alignment = Alignment.Center, cord = 24f,
                    cut = if (sel) s.secondaryContainer else s.background,
                )
            }
        }
    }
}
