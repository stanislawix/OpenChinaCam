package app.openchinacam.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openchinacam.data.CameraRecord
import app.openchinacam.driver.CameraDriver
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.FailureReason
import app.openchinacam.driver.SetupRequest
import app.openchinacam.driver.SetupResult
import app.openchinacam.platform.CameraNetwork
import app.openchinacam.platform.NearbyNetwork
import app.openchinacam.platform.ScanProblem
import app.openchinacam.platform.ScanState
import app.openchinacam.setup.InputError
import app.openchinacam.setup.Parsed
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.checkPassword
import app.openchinacam.setup.parseServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The Wi-Fi password lives only in this object's memory: no SavedStateHandle, no logging. */
class SetupViewModel(
    private val scan: () -> Flow<ScanState>,
    private val network: CameraNetwork,
    defaultServer: Flow<ServerAddress?>,
    private val setDefaultServer: suspend (ServerAddress) -> Unit,
    private val upsert: suspend (CameraRecord) -> Unit,
    private val driverFor: (CameraFamily) -> CameraDriver?,
    private val ziot: CameraDriver,
    private val now: () -> Long,
    private val tzMinutes: () -> Int,
    private val defaultName: (uid: String) -> String,
    private val phoneIp: () -> String?,
) : ViewModel() {
    private val _state = MutableStateFlow(SetupState())
    val state: StateFlow<SetupState> = _state

    private var scanJob: Job? = null
    private var sendJob: Job? = null
    private var serverTouched = false
    private var uid = ""

    init {
        viewModelScope.launch {
            defaultServer.collect { d ->
                _state.update { fixChoice(it.copy(defaultServer = d)) }
            }
        }
        startScan()
    }

    /** PHONE needs an address and MINE a default; until the user picks, prefer PHONE, then MINE, then OTHER. */
    private fun fixChoice(s: SetupState): SetupState {
        val fallback = if (s.defaultServer != null) ServerChoice.MINE else ServerChoice.OTHER
        val c = when {
            !serverTouched -> if (s.phoneIp != null) ServerChoice.PHONE else fallback
            s.serverChoice == ServerChoice.PHONE && s.phoneIp == null -> fallback
            s.serverChoice == ServerChoice.MINE && s.defaultServer == null -> ServerChoice.OTHER
            else -> s.serverChoice
        }
        return s.copy(serverChoice = c)
    }

    fun startScan() {
        scanJob?.cancel()
        _state.update { it.copy(throttled = false) }
        scanJob = viewModelScope.launch {
            // The scanner sends THROTTLED right before cached results; keep the flag so the list can say so.
            scan().collect { s -> _state.update { it.copy(scan = s, throttled = it.throttled || (s as? ScanState.Problem)?.problem == ScanProblem.THROTTLED) } }
        }
    }

    /** Restart on resume only when there is nothing useful yet (permission just granted, Wi-Fi just enabled). */
    fun rescanIfProblem() { if (_state.value.scan !is ScanState.Results) startScan() }

    fun selectAp(ap: NearbyNetwork) { if (ap.cameraSelectable) _state.update { it.copy(selectedAp = ap) } }

    fun selectTarget(t: NearbyNetwork) { if (t.targetSelectable) _state.update { it.copy(selectedTarget = t, inputError = null) } }

    fun setPassword(p: String) = _state.update { it.copy(password = p, inputError = null) }

    fun chooseServer(c: ServerChoice) {
        serverTouched = true
        _state.update { if ((c == ServerChoice.MINE && it.defaultServer == null) || (c == ServerChoice.PHONE && it.phoneIp == null)) it else it.copy(serverChoice = c, inputError = null) }
    }

    fun setOtherServer(t: String) = _state.update { it.copy(otherServerText = t, inputError = null) }

    fun setName(n: String) = _state.update { it.copy(name = n) }

    fun setShape(s: app.openchinacam.driver.CameraShape) = _state.update { it.copy(shape = s) }

    fun next() {
        val s = _state.value
        when (s.step) {
            Step.FIND -> if (s.selectedAp != null) _state.update { it.copy(step = Step.NETWORK) }
            Step.NETWORK -> if (s.selectedTarget != null) {
                val e = checkPassword(s.password)
                _state.update { if (e == null) fixChoice(it.copy(step = Step.SERVER, inputError = null, phoneIp = phoneIp())) else it.copy(inputError = e) }
            }
            Step.SERVER -> {
                val e = (parseServer(s.otherServerText) as? Parsed.Invalid)?.reason.takeIf { s.serverChoice == ServerChoice.OTHER }
                if (e != null || s.server == null) _state.update { it.copy(inputError = e) } else send()
            }
            else -> Unit
        }
    }

    /** False when the flow should be left instead. */
    fun back(): Boolean {
        val s = _state.value
        val prev = when (s.step) {
            Step.NETWORK -> Step.FIND
            Step.SERVER -> Step.NETWORK
            Step.SEND -> Step.SERVER
            else -> return false
        }
        sendJob?.cancel()
        _state.update { it.copy(step = prev, sending = false, result = null, notACamera = false, inputError = null) }
        return true
    }

    /** Leaves SEND for an earlier step (failure actions); cancels any running send. */
    fun restartFrom(step: Step) {
        sendJob?.cancel()
        _state.update { it.copy(step = step, sending = false, result = null, notACamera = false, inputError = null) }
    }

    fun send() {
        if (_state.value.serverChoice == ServerChoice.PHONE && !_state.value.sending) {
            // The phone may have changed network since the step was shown; never send a stale address.
            val ip = phoneIp()
            _state.update { it.copy(phoneIp = ip) } // keep PHONE selected (row shows disabled): never silently pick another server
            if (ip == null) return
        }
        val s = _state.value
        val ap = s.selectedAp ?: return
        val target = s.selectedTarget ?: return
        val server = s.server ?: return
        if (s.sending) return
        _state.update { it.copy(step = Step.SEND, sending = true, result = null, notACamera = false) }
        val prev = sendJob
        sendJob = viewModelScope.launch {
            prev?.cancelAndJoin() // never two network requests at once
            var notCamera = false
            val family = ap.family ?: CameraFamily.ZIOT
            val result = try {
                network.withCameraNetwork(ap.ssid) { sf, host ->
                    if (ap.family == null && !ziot.probe(sf, host)) {
                        notCamera = true
                        SetupResult.Failure(FailureReason.BAD_REPLY)
                    } else {
                        val driver = driverFor(family) ?: ziot
                        driver.configure(sf, host, SetupRequest(target.ssid, s.password, server, tzMinutes()))
                    }
                } ?: SetupResult.Failure(FailureReason.NO_CONNECTION)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // e.g. SecurityException from the socket factory: never crash, never stay "sending"
                SetupResult.Failure(FailureReason.NO_CONNECTION)
            }
            if (result is SetupResult.Accepted) {
                uid = result.uid
                if (s.serverChoice != ServerChoice.VENDOR && s.serverChoice != ServerChoice.PHONE && s.defaultServer == null) {
                    try { setDefaultServer(server) } catch (e: CancellationException) { throw e } catch (e: Exception) { /* camera is configured; no default is acceptable */ }
                }
                _state.update { it.copy(step = Step.DONE, sending = false, result = result, family = family, shape = family.defaultShape) }
            } else {
                _state.update { it.copy(sending = false, result = result, notACamera = notCamera) }
            }
        }
    }

    fun save() {
        val s = _state.value
        val ap = s.selectedAp ?: return
        val target = s.selectedTarget ?: return
        val server = s.server ?: return
        if (s.saved) return
        viewModelScope.launch {
            try {
                upsert(CameraRecord(uid, s.name.trim().ifEmpty { defaultName(uid) }, s.family, s.shape, target.ssid, server.toString(), now(), ap.ssid))
                _state.update { it.copy(saved = true, saveFailed = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saveFailed = true) }
            }
        }
    }
}
