package app.openchinacam.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.platform.NearbyNetwork
import app.openchinacam.platform.ScanProblem
import app.openchinacam.platform.ScanState
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.theme.Dimens

@Composable
internal fun ColumnScope.FindStep(state: SetupState, a: SetupActions, small: Boolean, permissionBlocked: Boolean) {
    val s = MaterialTheme.colorScheme
    StepScroll {
        Column {
            // The mockup's finger on the reset button was illustration only; the ring alone says "waiting".
            CameraArt(
                CameraShape.DOME, LightState.OFF,
                Modifier.padding(top = 8.dp).fillMaxWidth().height(if (small) 110.dp else 220.dp),
                searching = true, viewport = Rect(20f, 40f, 260f, 180f), alignment = Alignment.Center, cord = 40f,
            )
            StepHead(stringResource(R.string.find_title), null, Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 12.dp))
            Column(Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 16.dp)) {
                listOf(R.string.find_step1, R.string.find_step2).forEachIndexed { i, r ->
                    Row(Modifier.padding(top = if (i == 0) 0.dp else 8.dp)) {
                        Text("${i + 1}.", Modifier.padding(end = 6.dp), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(r), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 8.dp)) {
            when ((state.scan as? ScanState.Problem)?.problem) {
                ScanProblem.NO_PERMISSION -> if (permissionBlocked) Problem(stringResource(R.string.perm_rationale), stringResource(R.string.perm_open_settings), a.openAppSettings)
                else Problem(stringResource(R.string.perm_rationale), stringResource(R.string.perm_grant), a.requestPermission)
                ScanProblem.WIFI_OFF -> Problem(stringResource(R.string.wifi_off), stringResource(R.string.wifi_enable), a.openWifiSettings)
                ScanProblem.LOCATION_OFF -> Problem(stringResource(R.string.location_off), stringResource(R.string.location_enable), a.openLocationSettings)
                else -> {
                    Text(
                        stringResource(if (state.scan == null) R.string.find_searching else R.string.find_nearby),
                        Modifier.padding(top = 16.dp, bottom = 8.dp, start = 20.dp),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = s.onSurfaceVariant,
                    )
                    if (state.throttled) Text(
                        stringResource(R.string.scan_throttled), Modifier.padding(start = 20.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant,
                    )
                    state.aps.forEach { ap ->
                        ApRow(ap, ap == state.selectedAp, small) { a.selectAp(ap) }
                    }
                    TextButton(a.rescan, Modifier.padding(start = 8.dp)) { Text(stringResource(R.string.find_rescan), style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
    BottomBar {
        GoButton(stringResource(R.string.find_connect), a.next, enabled = state.selectedAp != null)
        Text(
            stringResource(R.string.find_hint), Modifier.fillMaxWidth().padding(top = 10.dp),
            style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun Problem(text: String, button: String, onClick: () -> Unit) = Column(Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp)) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton(onClick, Modifier.padding(top = 12.dp).height(48.dp)) { Text(button, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun ApRow(ap: NearbyNetwork, selected: Boolean, small: Boolean, onClick: () -> Unit) {
    val fam = ap.family
    val sub = when {
        fam == null -> stringResource(R.string.ap_unknown_sub)
        fam == CameraFamily.ZIOT -> stringResource(R.string.ap_ziot_sub)
        !fam.supported -> stringResource(R.string.ap_unsupported_sub, fam.displayName)
        else -> fam.displayName
    }
    RadioRow(selected, ap.cameraSelectable, small, onClick, ap.ssid, sub)
}
