package app.openchinacam.ui.cameras

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openchinacam.data.CameraRecord
import app.openchinacam.data.CameraRepository
import app.openchinacam.driver.CameraShape
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    private var expiry: Job? = null

    fun remove(uid: String) {
        viewModelScope.launch {
            val r = repo.remove(uid)
            lastRemoved.value = r
            expiry?.cancel()
            // Undo is on offer for 5 s; keyed on uid so a newer removal is never cleared by an older timer.
            expiry = r?.let { viewModelScope.launch { delay(UNDO_MS); if (lastRemoved.value?.uid == it.uid) lastRemoved.value = null } }
        }
    }

    fun setTalkGain(uid: String, gain: Int) {
        viewModelScope.launch { repo.update(uid) { it.copy(talkGain = gain) } }
    }

    fun undoRemove() {
        val r = lastRemoved.value ?: return
        expiry?.cancel()
        lastRemoved.value = null
        viewModelScope.launch { repo.restore(r) }
    }

    /** The snackbar was shown or dismissed: undo is no longer on offer. */
    fun clearRemoved() { expiry?.cancel(); lastRemoved.value = null }
}

private const val UNDO_MS = 5_000L

data class RowSubtitle(val shape: CameraShape, val isVendor: Boolean, val otherServer: String?)

fun rowSubtitle(r: CameraRecord, default: ServerAddress?): RowSubtitle {
    val vendor = r.server == VENDOR_SERVER.toString()
    return RowSubtitle(r.shape, vendor, r.server.takeIf { !vendor && default != null && it != default.toString() })
}

private val PL = Locale("pl")
private val listDay = DateTimeFormatter.ofPattern("d MMM", PL)
private val hhmm = DateTimeFormatter.ofPattern("HH:mm", PL)
private val detailFmt = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", PL)

/** Resource-free: the UI turns Today into the "dziś HH:mm" string resource. */
sealed interface ListDate {
    data class Today(val time: String) : ListDate
    data class Day(val text: String) : ListDate
}

fun formatListDate(epochMs: Long, now: Instant, zone: ZoneId): ListDate {
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    return if (t.toLocalDate() == now.atZone(zone).toLocalDate()) ListDate.Today(hhmm.format(t)) else ListDate.Day(listDay.format(t))
}

fun formatDetailDate(epochMs: Long, zone: ZoneId): String = detailFmt.format(Instant.ofEpochMilli(epochMs).atZone(zone))
