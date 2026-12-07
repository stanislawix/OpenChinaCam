package app.openchinacam.ui.cameras

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.openchinacam.R
import app.openchinacam.data.CameraRecord
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import app.openchinacam.ui.art.CameraArt
import app.openchinacam.ui.art.LightState
import app.openchinacam.ui.theme.Dimens
import app.openchinacam.ui.theme.OccTokens
import java.time.ZoneId

@Composable
fun CameraDetailScreen(
    cam: CameraRecord,
    defaultServer: ServerAddress?,
    onBack: () -> Unit,
    onRemove: () -> Unit,
    onChange: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Small phones (mockup: container max-height 700): drop the lamp, the path label and the date.
    val small = maxHeight < 700.dp
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 4.dp, start = 12.dp, end = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onBack, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.sym_arrow_back), stringResource(R.string.back)) }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton({ menu = true }, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.sym_more_vert), stringResource(R.string.more_options)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.remove_from_list)) },
                        leadingIcon = { Icon(painterResource(R.drawable.sym_delete), null) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = Dimens.margin, top = if (small) 20.dp else 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f).padding(bottom = 8.dp)) {
                Text(cam.name, style = MaterialTheme.typography.displayLarge)
                Text(
                    stringResource(R.string.detail_sub, shapeLabel(cam.shape), cam.family.displayName, cam.uid),
                    Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = scheme.onSurfaceVariant,
                )
            }
            if (!small) CameraArt(
                cam.shape, LightState.ON, Modifier.size(width = 132.dp, height = 170.dp),
                panDeg = 10f, viewport = Rect(40f, 0f, 200f, 240f), alignment = Alignment.TopCenter, cord = -6f,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = Dimens.margin)) {
            if (!small) Text(
                stringResource(R.string.path_label), Modifier.padding(top = 36.dp, bottom = 14.dp),
                style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
            )
            val vendor = cam.server == VENDOR_SERVER.toString()
            Hop(R.drawable.sym_videocam, stringResource(R.string.hop_camera), stringResource(R.string.hop_ap, cam.apName), first = true)
            Hop(R.drawable.sym_wifi, cam.ssid, stringResource(R.string.wifi_band))
            Hop(R.drawable.sym_dns, cam.server, stringResource(if (vendor) R.string.server_vendor else R.string.server_mine), last = true, tnum = true)
            if (!small) Text(
                stringResource(R.string.configured_at, formatDetailDate(cam.configuredAtEpochMs, zone)),
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = scheme.onSurfaceVariant,
            )
        }
        Column(Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 12.dp, bottom = 16.dp).navigationBarsPadding()) {
            OutlinedButton(
                onChange, Modifier.fillMaxWidth().height(56.dp), shape = CircleShape,
                border = BorderStroke(1.dp, scheme.outline), colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onSurface),
            ) {
                Icon(painterResource(R.drawable.sym_restart_alt), null, Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.change_network), style = MaterialTheme.typography.labelLarge)
            }
            Text(
                stringResource(R.string.needs_reset), Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
            )
        }
    }
    }
}

@Composable
private fun Hop(icon: Int, title: String, sub: String, first: Boolean = false, last: Boolean = false, tnum: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val rail = OccTokens.ink3
    Row(Modifier.height(IntrinsicSize.Min)) {
        Box(
            Modifier.width(32.dp).fillMaxHeight().drawBehind {
                val x = size.width / 2
                drawLine(rail, Offset(x, if (first) 16.dp.toPx() else 0f), Offset(x, if (last) 16.dp.toPx() else size.height), 2.dp.toPx())
            },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.size(32.dp).background(scheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, Modifier.size(18.dp))
            }
        }
        Column(Modifier.padding(start = 14.dp, top = 5.dp, bottom = 20.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.merge(if (tnum) Tnum else androidx.compose.ui.text.TextStyle()), fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = scheme.onSurfaceVariant)
        }
    }
}
