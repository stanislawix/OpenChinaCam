package app.openchinacam

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.openchinacam.data.CameraRepository
import android.net.ConnectivityManager
import app.openchinacam.platform.CameraApConnector
import app.openchinacam.platform.WifiScanner
import app.openchinacam.setup.Parsed
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.parseServer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AppContainer(private val context: Context) {
    val wifiScanner by lazy { WifiScanner(context.applicationContext) }
    val cameraConnector by lazy { CameraApConnector(context.applicationContext.getSystemService(ConnectivityManager::class.java)) }

    /** App lifetime: camera links outlive a screen so their STOP can flush after back-navigation. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // IO: the DataStore serializer does blocking file I/O.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val cameras = CameraRepository(File(context.filesDir, "cameras.json"), scope)

    private val prefs = PreferenceDataStoreFactory.create(scope = scope) { File(context.filesDir, "settings.preferences_pb") }
    private val defaultServerKey = stringPreferencesKey("default_server")

    /** Absent until a first setup with an own server saves it. */
    val defaultServer: Flow<ServerAddress?> = prefs.data.map { p ->
        (parseServer(p[defaultServerKey] ?: return@map null) as? Parsed.Ok)?.value
    }

    suspend fun setDefaultServer(s: ServerAddress) { prefs.edit { it[defaultServerKey] = s.toString() } }
}

class OccApp : Application() {
    val container by lazy { AppContainer(this) }
}
