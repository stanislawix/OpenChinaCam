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
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.openchinacam.live.ZiotCameraServer
import app.openchinacam.platform.AndroidAudioIo
import app.openchinacam.platform.phoneWifiIpv4
import app.openchinacam.setup.VENDOR_SERVER
import app.openchinacam.ui.live.LiveActions
import app.openchinacam.ui.live.LiveRouteScreen
import app.openchinacam.ui.live.LiveViewModel
import app.openchinacam.ui.setup.SetupScreen
import app.openchinacam.ui.setup.SetupViewModel
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

@Serializable object CamerasRoute
@Serializable data class CameraDetailRoute(val uid: String)
@Serializable data class LiveRoute(val uid: String)
@Serializable object SetupRoute

@Composable
fun OccNav(vm: CamerasViewModel) {
    val nav = rememberNavController()
    val state by vm.state.collectAsStateWithLifecycle()
    NavHost(nav, startDestination = CamerasRoute) {
        composable<CamerasRoute> {
            CamerasScreen(state, onAdd = { nav.navigate(SetupRoute) }, onOpen = { uid ->
                val vendor = state.cameras.firstOrNull { it.uid == uid }?.server == VENDOR_SERVER.toString()
                nav.navigate(if (vendor) CameraDetailRoute(uid) else LiveRoute(uid))
            }, onUndo = vm::undoRemove)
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
        composable<LiveRoute> { entry ->
            val uid = entry.toRoute<LiveRoute>().uid
            val cam = state.cameras.firstOrNull { it.uid == uid }
            LaunchedEffect(cam == null, state.loaded) { if (cam == null && state.loaded) nav.popBackStack() }
            if (cam != null) {
                val app = LocalContext.current.applicationContext as OccApp
                val liveVm: LiveViewModel = viewModel(key = "live-$uid") {
                    LiveViewModel(
                        cam, ZiotCameraServer(uid),
                        decode = ::decodeCameraJpeg,
                        phoneIp = { phoneWifiIpv4(app.getSystemService(ConnectivityManager::class.java), app.container.cameraConnector.heldNetwork) },
                        audio = AndroidAudioIo(app), linkScope = app.container.appScope,
                    )
                }
                LiveRouteScreen(
                    liveVm, cam,
                    LiveActions(
                        onBack = { nav.popBackStack() }, onDetails = { nav.navigate(CameraDetailRoute(uid)) },
                        onRemove = { vm.remove(uid) }, onReconfigure = { nav.navigate(SetupRoute) },
                        onTalkGain = { vm.setTalkGain(uid, it) },
                    ),
                )
            }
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
                    phoneIp = { phoneWifiIpv4(ctx.getSystemService(ConnectivityManager::class.java), c.cameraConnector.heldNetwork) },
                )
            }
            SetupScreen(vm, onExit = { nav.popBackStack() })
        }
    }
}

/** The camera sends 640x480; the LAN is untrusted, so a huge declared size is refused before any pixels are allocated. */
private fun decodeCameraJpeg(b: ByteArray): ImageBitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(b, 0, b.size, o)
    if (o.outWidth !in 1..1920 || o.outHeight !in 1..1080) return null
    return BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
}
