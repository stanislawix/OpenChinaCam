package app.openchinacam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.openchinacam.ui.cameras.CameraDetailScreen
import app.openchinacam.ui.cameras.CamerasScreen
import app.openchinacam.ui.cameras.CamerasViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import app.openchinacam.driver.ZiotDriver
import app.openchinacam.driver.driverFor
import app.openchinacam.ui.setup.SetupScreen
import app.openchinacam.ui.setup.SetupViewModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

@Serializable object CamerasRoute
@Serializable data class CameraDetailRoute(val uid: String)
@Serializable object SetupRoute

@Composable
fun OccNav(vm: CamerasViewModel) {
    val nav = rememberNavController()
    val state by vm.state.collectAsStateWithLifecycle()
    NavHost(nav, startDestination = CamerasRoute) {
        composable<CamerasRoute> {
            CamerasScreen(state, onAdd = { nav.navigate(SetupRoute) }, onOpen = { nav.navigate(CameraDetailRoute(it)) }, onUndo = vm::undoRemove)
        }
        composable<CameraDetailRoute> { entry ->
            val uid = entry.toRoute<CameraDetailRoute>().uid
            val cam = state.cameras.firstOrNull { it.uid == uid }
            // Gone (removed here): leave instead of showing a stale screen.
            LaunchedEffect(cam == null, state.loaded) { if (cam == null && state.loaded) nav.popBackStack() }
            if (cam != null) CameraDetailScreen(
                cam, state.defaultServer,
                onBack = { nav.popBackStack() },
                onRemove = { vm.remove(uid) },
                onChange = { nav.navigate(SetupRoute) },
            )
        }
        composable<SetupRoute> {
            val c = (LocalContext.current.applicationContext as OccApp).container
            val ctx = LocalContext.current.applicationContext
            val vm: SetupViewModel = viewModel {
                SetupViewModel(
                    scan = c.wifiScanner::scan, network = c.cameraConnector, defaultServer = c.defaultServer,
                    setDefaultServer = c::setDefaultServer, upsert = c.cameras::upsert,
                    driverFor = ::driverFor, ziot = ZiotDriver(), now = System::currentTimeMillis,
                    tzMinutes = { ZoneId.systemDefault().rules.getOffset(Instant.now()).totalSeconds / 60 },
                    defaultName = { ctx.getString(R.string.camera_default_name, it.takeLast(4)) },
                )
            }
            SetupScreen(vm, onExit = { nav.popBackStack() })
        }
    }
}
