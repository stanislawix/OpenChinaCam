package app.openchinacam.ui.setup

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import app.openchinacam.R
import app.openchinacam.setup.InputError
import app.openchinacam.ui.cameras.Tnum
import app.openchinacam.ui.theme.Dimens
import app.openchinacam.ui.theme.OccTokens

class SetupActions(
    val selectAp: (app.openchinacam.platform.NearbyNetwork) -> Unit = {},
    val selectTarget: (app.openchinacam.platform.NearbyNetwork) -> Unit = {},
    val setPassword: (String) -> Unit = {},
    val chooseServer: (ServerChoice) -> Unit = {},
    val setOtherServer: (String) -> Unit = {},
    val setName: (String) -> Unit = {},
    val setShape: (app.openchinacam.driver.CameraShape) -> Unit = {},
    val next: () -> Unit = {},
    val back: () -> Unit = {},
    val close: () -> Unit = {},
    val retry: () -> Unit = {},
    val changeCamera: () -> Unit = {},
    val fixData: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
    val requestPermission: () -> Unit = {},
    val openWifiSettings: () -> Unit = {},
    val openLocationSettings: () -> Unit = {},
    val rescan: () -> Unit = {},
)

/** Android 12+ ignores a FINE-only request, so COARSE goes with it. */
fun scanPermissions(sdk: Int): List<String> = buildList {
    add("android.permission.ACCESS_FINE_LOCATION")
    add("android.permission.ACCESS_COARSE_LOCATION")
    if (sdk >= 33) add("android.permission.NEARBY_WIFI_DEVICES")
}

/** Stateful entry: owns permission launcher, system back and leaving the flow. */
@Composable
fun SetupScreen(vm: SetupViewModel, onExit: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var blocked by remember { mutableStateOf(false) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        // Denied and Android will not ask again: only the app's system settings can grant it now.
        val act = context as? android.app.Activity
        // Approximate-only location still hides SSIDs, so FINE decides.
        blocked = r[android.Manifest.permission.ACCESS_FINE_LOCATION] != true && act?.shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_FINE_LOCATION) == false
        vm.startScan()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.rescanIfProblem() }
    LaunchedEffect(state.saved) { if (state.saved) onExit() }
    val close = { if (state.step == Step.DONE) vm.save() else onExit() }
    BackHandler { if (state.step == Step.DONE) vm.save() else if (!vm.back()) onExit() }
    SetupContent(
        state,
        SetupActions(
            selectAp = vm::selectAp, selectTarget = vm::selectTarget, setPassword = vm::setPassword,
            chooseServer = vm::chooseServer, setOtherServer = vm::setOtherServer, setName = vm::setName, setShape = vm::setShape,
            next = vm::next, back = { if (!vm.back()) onExit() }, close = close, retry = vm::send,
            changeCamera = { vm.restartFrom(Step.FIND) }, fixData = { vm.restartFrom(Step.NETWORK) },
            openAppSettings = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
            },
            requestPermission = {
                perms.launch(scanPermissions(android.os.Build.VERSION.SDK_INT).toTypedArray())
            },
            openWifiSettings = { context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) },
            openLocationSettings = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
            rescan = vm::startScan,
        ),
        permissionBlocked = blocked,
    )
}

/** Stateless so screenshots can render any step. [signature] drives the lamp on SEND and DONE. */
@Composable
fun SetupContent(state: SetupState, a: SetupActions, signature: Signature = rememberSignature(state), permissionBlocked: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val small = maxHeight < 700.dp
        Column(Modifier.fillMaxSize().imePadding()) {
            val done = state.step == Step.DONE && signature.phase == Phase.READY
            val stepNo = when (state.step) { Step.FIND -> 1; Step.NETWORK -> 2; Step.SERVER -> 3; else -> 4 }
            StepBar(
                if (done) stringResource(R.string.setup_done_label) else stringResource(R.string.setup_step, stepNo),
                back = state.step == Step.NETWORK || state.step == Step.SERVER,
                onClick = if (state.step == Step.NETWORK || state.step == Step.SERVER) a.back else a.close,
            )
            Progress(stepNo)
            when (state.step) {
                Step.FIND -> FindStep(state, a, small, permissionBlocked)
                Step.NETWORK -> NetworkStep(state, a, small)
                Step.SERVER -> ServerStep(state, a, small)
                Step.SEND, Step.DONE -> SendDoneStep(state, a, signature)
            }
        }
    }
}

@Composable
private fun StepBar(label: String, back: Boolean, onClick: () -> Unit) {
    Row(Modifier.statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick, Modifier.size(48.dp)) {
            Icon(
                painterResource(if (back) R.drawable.sym_arrow_back else R.drawable.sym_close),
                stringResource(if (back) R.string.back else R.string.close),
            )
        }
        Text(
            label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Progress(step: Int) {
    val s = MaterialTheme.colorScheme
    Row(Modifier.padding(horizontal = Dimens.margin).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(4) { Box(Modifier.weight(1f).height(4.dp).background(if (it < step) s.onSurface else s.surfaceContainerHighest, CircleShape)) }
    }
}

/**
 * Scrolling middle with a 24dp fade at the bottom. Children share at least the region's height and are
 * spread (SpaceBetween), which stands in for the mockup's flex spacer.
 */
@Composable
internal fun ColumnScope.StepScroll(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val h = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().heightIn(min = h), verticalArrangement = Arrangement.SpaceBetween, content = content)
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))),
        )
    }
}

@Composable
internal fun BottomBar(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(start = Dimens.margin, end = Dimens.margin, top = 12.dp, bottom = 16.dp).navigationBarsPadding(), content = content)

@Composable
internal fun GoButton(text: String, onClick: () -> Unit, enabled: Boolean = true, icon: Int? = null) = Button(
    onClick, Modifier.fillMaxWidth().height(56.dp), enabled = enabled, shape = CircleShape,
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
) {
    if (icon != null) { Icon(painterResource(icon), null, Modifier.size(22.dp)); Spacer10() }
    Text(text, style = MaterialTheme.typography.labelLarge)
}

@Composable private fun Spacer10() = Box(Modifier.width(10.dp))

@Composable
internal fun StepHead(title: String, sub: String?, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (sub != null) Text(sub, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 24dp dot column + text column, 20dp radius, selected = secondary container. Disabled rows keep ink-3 text. */
@Composable
internal fun RadioRow(
    selected: Boolean, enabled: Boolean, small: Boolean, onClick: () -> Unit,
    title: String, sub: String?, modifier: Modifier = Modifier, extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val s = MaterialTheme.colorScheme
    val ink = if (enabled) s.onSurface else OccTokens.ink3
    val inkSub = if (enabled) s.onSurfaceVariant else OccTokens.ink3
    val v = if (small) 10.dp else 14.dp
    Row(
        modifier.fillMaxWidth()
            .background(if (selected) s.secondaryContainer else Color.Transparent, RoundedCornerShape(20.dp))
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = v),
    ) {
        val ring = if (selected) s.onSurface else if (enabled) s.onSurfaceVariant else OccTokens.ink3
        Canvas(Modifier.padding(top = 3.dp, start = 2.dp).size(20.dp)) {
            drawCircle(ring, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            if (selected) drawCircle(ring, 4.dp.toPx(), Offset(size.width / 2, size.height / 2))
        }
        Box(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge.merge(Tnum).copy(fontSize = 16.sp, lineHeight = 24.sp), color = ink)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = inkSub)
            extra?.invoke(this)
        }
    }
}

@Composable
internal fun errorText(e: InputError?): String? = when (e) {
    null -> null
    InputError.PASSWORD_TOO_SHORT -> stringResource(R.string.err_pass_short)
    InputError.PASSWORD_TOO_LONG -> stringResource(R.string.err_pass_long)
    InputError.SERVER_EMPTY -> stringResource(R.string.err_server_empty)
    InputError.SERVER_NO_PORT -> stringResource(R.string.err_server_no_port)
    InputError.SERVER_BAD_PORT -> stringResource(R.string.err_server_bad_port)
    InputError.SERVER_HAS_SPACES -> stringResource(R.string.err_server_spaces)
    InputError.SERVER_TOO_LONG -> stringResource(R.string.err_server_long)
    InputError.SSID_EMPTY, InputError.SSID_TOO_LONG -> stringResource(R.string.err_server_empty)
}

