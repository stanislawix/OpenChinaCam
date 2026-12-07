package app.openchinacam

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.openchinacam.ui.cameras.CameraDetailScreen
import app.openchinacam.ui.cameras.CamerasScreen
import app.openchinacam.ui.cameras.CamerasViewModel
import kotlinx.coroutines.delay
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
            // Undo is on offer for a few seconds, then the removal is final.
            LaunchedEffect(state.lastRemoved) {
                if (state.lastRemoved != null) { delay(5_000); vm.clearRemoved() }
            }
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
        composable<SetupRoute> { Text("Setup (Task 11)", Modifier) }
    }
}
