package app.openchinacam.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.openchinacam.R
import app.openchinacam.setup.VENDOR_SERVER
import app.openchinacam.ui.cameras.Tnum
import app.openchinacam.ui.theme.Dimens

@Composable
internal fun ColumnScope.ServerStep(state: SetupState, a: SetupActions, small: Boolean) {
    val s = MaterialTheme.colorScheme
    StepScroll {
        Column {
            StepHeadWithLamp(stringResource(R.string.server_title), if (small) null else stringResource(R.string.server_sub), 14f, small)
            Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 20.dp)) {
                RadioRow(
                    state.serverChoice == ServerChoice.PHONE, state.phoneIp != null, small, { a.chooseServer(ServerChoice.PHONE) },
                    stringResource(R.string.server_phone), if (state.phoneIp == null) stringResource(R.string.server_phone_off) else null,
                ) {
                    if (state.phoneIp != null) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = s.onSurface)) { append("${state.phoneIp}:8882") }
                                append(stringResource(R.string.server_phone_suffix))
                            },
                            style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = s.onSurfaceVariant,
                        )
                        Text(
                            buildAnnotatedString { appendInlineContent("info"); append(" "); append(stringResource(R.string.server_phone_info)) },
                            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant,
                            inlineContent = mapOf(
                                "info" to InlineTextContent(Placeholder(18.sp, 18.sp, PlaceholderVerticalAlign.TextCenter)) {
                                    Icon(painterResource(R.drawable.sym_info), null, Modifier.size(18.dp), tint = s.onSurfaceVariant)
                                },
                            ),
                        )
                    }
                }
                state.defaultServer?.let { d ->
                    RadioRow(
                        state.serverChoice == ServerChoice.MINE, true, small, { a.chooseServer(ServerChoice.MINE) },
                        stringResource(R.string.server_mine), null,
                    ) {
                        // Address in ink, the explanation quieter, as in the mockup.
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = s.onSurface)) { append(d.toString()) }
                                append(stringResource(R.string.server_mine_suffix))
                            },
                            style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = s.onSurfaceVariant,
                        )
                    }
                }
                val other = state.serverChoice == ServerChoice.OTHER
                RadioRow(
                    other, true, small, { a.chooseServer(ServerChoice.OTHER) },
                    stringResource(R.string.server_other), if (small || other) null else stringResource(R.string.server_other_sub),
                ) { if (other) OtherField(state, a) }
                RadioRow(
                    state.serverChoice == ServerChoice.VENDOR, true, small, { a.chooseServer(ServerChoice.VENDOR) },
                    stringResource(R.string.server_vendor), VENDOR_SERVER.toString(),
                ) {
                    // Globe sits inline so wrapped lines return to the left edge, as in the mockup.
                    Text(
                        buildAnnotatedString { appendInlineContent("globe"); append(" "); append(stringResource(R.string.server_vendor_warn)) },
                        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant,
                        inlineContent = mapOf(
                            "globe" to InlineTextContent(Placeholder(18.sp, 18.sp, PlaceholderVerticalAlign.TextCenter)) {
                                Icon(painterResource(R.drawable.sym_public), null, Modifier.size(18.dp), tint = s.onSurfaceVariant)
                            },
                        ),
                    )
                }
            }
        }
    }
    BottomBar {
        Row(Modifier.padding(bottom = 14.dp)) {
            Icon(painterResource(R.drawable.sym_info), null, Modifier.size(20.dp), tint = s.onSurfaceVariant)
            Text(
                stringResource(R.string.server_info), Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant,
            )
        }
        GoButton(stringResource(R.string.server_send), a.next, icon = R.drawable.sym_send)
    }
}

@Composable
private fun OtherField(state: SetupState, a: SetupActions) {
    val s = MaterialTheme.colorScheme
    val err = errorText(state.inputError)
    OutlinedTextField(
        state.otherServerText, a.setOtherServer, Modifier.fillMaxWidth().padding(top = 6.dp), // floating label adds 8dp above the border
        label = { Text(stringResource(R.string.server_field)) }, placeholder = { Text("192.168.0.50:8882") },
        singleLine = true, isError = err != null, supportingText = err?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { a.next() }),
        shape = RoundedCornerShape(12.dp), textStyle = MaterialTheme.typography.bodyLarge.merge(Tnum),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = s.onSurface, unfocusedBorderColor = s.outline, focusedLabelColor = s.onSurface,
            unfocusedLabelColor = s.onSurfaceVariant, cursorColor = s.onSurface,
        ),
    )
}
