package app.openchinacam.ui.cameras

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openchinacam.data.CameraRecord
import app.openchinacam.data.CameraRepository
import app.openchinacam.driver.CameraShape
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [loaded] is false until the first read, so the screen shows nothing instead of flashing the empty state. */
data class CamerasState(
    val cameras: List<CameraRecord> = emptyList(),
    val defaultServer: ServerAddress? = null,
    val lastRemoved: CameraRecord? = null,
    val loaded: Boolean = false,
)

class CamerasViewModel(private val repo: CameraRepository, defaultServer: Flow<ServerAddress?>) : ViewModel() {
    private val lastRemoved = MutableStateFlow<CameraRecord?>(null)

    val state: StateFlow<CamerasState> =
        combine(repo.cameras, defaultServer, lastRemoved) { c, d, r -> CamerasState(c, d, r, loaded = true) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, CamerasState())

    fun remove(uid: String) {
        viewModelScope.launch { lastRemoved.value = repo.remove(uid) }
    }

    fun undoRemove() {
        val r = lastRemoved.value ?: return
        lastRemoved.value = null
        viewModelScope.launch { repo.restore(r) }
    }

    /** The snackbar was shown or dismissed: undo is no longer on offer. */
    fun clearRemoved() { lastRemoved.value = null }
}

data class RowSubtitle(val label: String, val isVendor: Boolean, val otherServer: String?)

// App is Polish-only, so labels live here and stay testable without Android resources.
fun shapeLabel(s: CameraShape) = when (s) {
    CameraShape.BULB -> "Żarówka"
    CameraShape.DOME -> "Kopułka"
    CameraShape.PTZ -> "Obrotowa zewnętrzna"
    CameraShape.BULLET -> "Tubka"
    CameraShape.CUBE -> "Kostka"
}

fun rowSubtitle(r: CameraRecord, default: ServerAddress?): RowSubtitle {
    val vendor = r.server == VENDOR_SERVER.toString()
    return RowSubtitle(shapeLabel(r.shape), vendor, r.server.takeIf { !vendor && default != null && it != default.toString() })
}

private val PL = Locale("pl")
private val listDay = DateTimeFormatter.ofPattern("d MMM", PL)
private val hhmm = DateTimeFormatter.ofPattern("HH:mm", PL)
private val detailFmt = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", PL)

fun formatListDate(epochMs: Long, now: Instant, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    return if (t.toLocalDate() == LocalDate.ofInstant(now, zone)) "dziś ${hhmm.format(t)}" else listDay.format(t)
}

fun formatDetailDate(epochMs: Long, zone: ZoneId): String = detailFmt.format(Instant.ofEpochMilli(epochMs).atZone(zone))
