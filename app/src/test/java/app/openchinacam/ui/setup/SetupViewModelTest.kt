package app.openchinacam.ui.setup

import app.openchinacam.data.CameraRecord
import app.openchinacam.driver.CameraDriver
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.driver.FailureReason
import app.openchinacam.driver.SetupRequest
import app.openchinacam.driver.SetupResult
import app.openchinacam.platform.CameraNetwork
import app.openchinacam.platform.NearbyNetwork
import app.openchinacam.platform.Security
import app.openchinacam.platform.ScanProblem
import app.openchinacam.platform.ScanState
import app.openchinacam.setup.InputError
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import javax.net.SocketFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeNet(var joins: Boolean = true) : CameraNetwork {
    var requested = mutableListOf<String>()
    var released = 0
    override suspend fun <T> withCameraNetwork(apSsid: String, timeoutMs: Long, block: suspend (SocketFactory, String) -> T): T? {
        requested += apSsid
        try {
            if (!joins) return null
            return block(SocketFactory.getDefault(), "192.168.1.1")
        } finally { released++ }
    }
}

private class FakeDriver(var probe: Boolean = true, var result: SetupResult = SetupResult.Accepted("880012345678")) : CameraDriver {
    override val family = CameraFamily.ZIOT
    var probed = 0
    var throwOnConfigure: Exception? = null
    var hang = false
    var request: SetupRequest? = null
    var host: String? = null
    override suspend fun probe(socketFactory: SocketFactory, cameraHost: String): Boolean { probed++; return probe }
    override suspend fun configure(socketFactory: SocketFactory, cameraHost: String, request: SetupRequest): SetupResult {
        throwOnConfigure?.let { throw it }
        if (hang) kotlinx.coroutines.awaitCancellation()
        this.request = request; host = cameraHost; return result
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private val ziot = NearbyNetwork("ZIOTA_880012345678", 2437, false, Security.OPEN, -50)
    private val robot = NearbyNetwork("robot_A1B2C3", 2412, false, Security.OPEN, -60)
    private val unknown = NearbyNetwork("HX-CAM-77", 2412, false, Security.OPEN, -62)
    private val secured5 = NearbyNetwork("MyHomeNet-5G", 5180, true, Security.WPA2, -50)
    private val home = NearbyNetwork("MyHomeNet", 2412, true, Security.WPA2, -50)
    private val wpa3 = NearbyNetwork("Sae-only", 2412, true, Security.WPA3_ONLY, -50)
    private val def = ServerAddress("192.168.0.50", 8882)

    private val scan = MutableSharedFlow<ScanState>(replay = 1)
    private val net = FakeNet()
    private val driver = FakeDriver()
    private val saved = mutableListOf<CameraRecord>()
    private var defaultSet: ServerAddress? = null
    private val defaults = MutableStateFlow<ServerAddress?>(def)

    private var upsertFails = false
    private var defaultFails = false
    private var ip: String? = null

    private fun vm() = SetupViewModel(
        scan = { scan }, network = net, defaultServer = defaults,
        setDefaultServer = { if (defaultFails) throw java.io.IOException("store"); defaultSet = it }, upsert = { if (upsertFails) throw java.io.IOException("disk"); saved += it },
        driverFor = { if (it == CameraFamily.ZIOT) driver else null }, ziot = driver,
        now = { 1234L }, tzMinutes = { 60 }, defaultName = { "Kamera ${it.takeLast(4)}" }, phoneIp = { ip },
    )

    private fun results(vararg n: NearbyNetwork) = scan.tryEmit(ScanState.Results(n.toList()))

    private fun SetupViewModel.toServer(target: NearbyNetwork = home) {
        selectAp(ziot); next(); selectTarget(target); setPassword("password1"); next()
    }

    @Test fun listShowsKnownFamiliesAndOpenApsOnly() {
        results(ziot, robot, unknown, secured5, home)
        val vm = vm()
        assertEquals(listOf(ziot, robot, unknown), vm.state.value.aps)
    }

    @Test fun unsupportedApCannotBeSelected() {
        results(ziot, robot); val vm = vm()
        vm.selectAp(robot)
        assertNull(vm.state.value.selectedAp)
        vm.next(); assertEquals(Step.FIND, vm.state.value.step)
    }

    @Test fun problemsExposedAsIs() {
        val vm = vm()
        for (p in ScanProblem.values()) {
            scan.tryEmit(ScanState.Problem(p))
            assertEquals(ScanState.Problem(p), vm.state.value.scan)
        }
    }

    @Test fun throttledSurvivesCachedResults() {
        val vm = vm()
        scan.tryEmit(ScanState.Problem(ScanProblem.THROTTLED)); results(ziot)
        assertTrue(vm.state.value.throttled)
        assertEquals(listOf(ziot), vm.state.value.aps)
    }

    @Test fun targetsMarkBandAndWpa3Unselectable() {
        results(ziot, home, secured5, wpa3); val vm = vm()
        assertEquals(listOf(home, secured5, wpa3), vm.state.value.targets)
        vm.selectAp(ziot); vm.next()
        vm.selectTarget(secured5); assertNull(vm.state.value.selectedTarget)
        vm.selectTarget(wpa3); assertNull(vm.state.value.selectedTarget)
        vm.selectTarget(home); assertEquals(home, vm.state.value.selectedTarget)
    }

    @Test fun shortPasswordBlocksNext() {
        results(ziot, home); val vm = vm()
        vm.selectAp(ziot); vm.next(); vm.selectTarget(home); vm.setPassword("1234567"); vm.next()
        assertEquals(Step.NETWORK, vm.state.value.step)
        assertEquals(InputError.PASSWORD_TOO_SHORT, vm.state.value.inputError)
        vm.setPassword("12345678"); assertNull(vm.state.value.inputError)
        vm.next(); assertEquals(Step.SERVER, vm.state.value.step)
    }

    @Test fun nextWithoutTargetStays() {
        results(ziot, home); val vm = vm()
        vm.selectAp(ziot); vm.next(); vm.setPassword("password1"); vm.next()
        assertEquals(Step.NETWORK, vm.state.value.step)
    }

    @Test fun backWalksSteps() {
        results(ziot, home); val vm = vm()
        vm.toServer()
        assertTrue(vm.back()); assertEquals(Step.NETWORK, vm.state.value.step)
        assertTrue(vm.back()); assertEquals(Step.FIND, vm.state.value.step)
        assertFalse(vm.back())
    }

    @Test fun defaultServerPreselectsMineElseOther() {
        assertEquals(ServerChoice.MINE, vm().state.value.serverChoice)
        defaults.value = null
        val v = vm()
        assertEquals(ServerChoice.OTHER, v.state.value.serverChoice)
        v.chooseServer(ServerChoice.MINE); assertEquals(ServerChoice.OTHER, v.state.value.serverChoice)
    }

    @Test fun phoneIsDefaultServerAndNeverSavedAsDefault() {
        ip = "192.168.0.23"; defaults.value = null
        results(ziot, home); val vm = vm(); vm.toServer()
        assertEquals(ServerChoice.PHONE, vm.state.value.serverChoice)
        assertEquals(ServerAddress("192.168.0.23", 8882), vm.state.value.server)
        vm.next(); vm.save()
        assertEquals("192.168.0.23:8882", saved.single().server)
        assertNull(defaultSet)
    }

    @Test fun phoneBeatsExistingDefault() {
        ip = "192.168.0.23"
        results(ziot, home); val vm = vm(); vm.toServer()
        assertEquals(ServerChoice.PHONE, vm.state.value.serverChoice)
    }

    @Test fun sendUsesFreshPhoneIp() {
        ip = "192.168.0.23"
        results(ziot, home); val vm = vm(); vm.toServer()
        ip = "10.0.0.7"; vm.next(); vm.save()
        assertEquals(ServerAddress("10.0.0.7", 8882), driver.request?.server)
        assertEquals("10.0.0.7:8882", saved.single().server)
    }

    @Test fun sendWithoutPhoneIpStaysOnServer() {
        ip = "192.168.0.23"
        results(ziot, home); val vm = vm(); vm.toServer()
        ip = null; vm.next()
        assertEquals(Step.SERVER, vm.state.value.step)
        assertNull(driver.request)
        assertEquals(0, net.released)
        assertNull(vm.state.value.phoneIp)
        assertEquals(ServerChoice.PHONE, vm.state.value.serverChoice) // never auto-switched
        vm.next() // a second tap must not configure a server the user did not choose
        assertEquals(Step.SERVER, vm.state.value.step)
        assertNull(driver.request)
        assertEquals(ServerChoice.PHONE, vm.state.value.serverChoice)
    }

    @Test fun noPhoneIpIgnoresPhoneChoice() {
        results(ziot, home); val vm = vm(); vm.toServer()
        assertEquals(ServerChoice.MINE, vm.state.value.serverChoice)
        vm.chooseServer(ServerChoice.PHONE)
        assertEquals(ServerChoice.MINE, vm.state.value.serverChoice)
    }

    @Test fun serverChoicesResolve() {
        results(ziot, home); val vm = vm(); vm.toServer()
        assertEquals(def, vm.state.value.server)
        vm.chooseServer(ServerChoice.OTHER); vm.setOtherServer("192.168.0.50"); vm.next()
        assertEquals(InputError.SERVER_NO_PORT, vm.state.value.inputError)
        assertEquals(Step.SERVER, vm.state.value.step)
        vm.chooseServer(ServerChoice.VENDOR)
        assertEquals(VENDOR_SERVER, vm.state.value.server)
        assertNull(vm.state.value.inputError)
    }

    @Test fun acceptedGoesDoneWithDefaultShapeAndRequest() {
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        val s = vm.state.value
        assertEquals(Step.DONE, s.step)
        assertEquals(CameraShape.BULB, s.shape)
        assertEquals(SetupRequest("MyHomeNet", "password1", def, 60), driver.request)
        assertEquals(listOf("ZIOTA_880012345678"), net.requested)
        assertEquals(1, net.released)
        assertEquals(0, driver.probed)
    }

    @Test fun noReplyStaysOnSendAndReleases() {
        driver.result = SetupResult.Failure(FailureReason.NO_REPLY)
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        assertEquals(Step.SEND, vm.state.value.step)
        assertEquals(SetupResult.Failure(FailureReason.NO_REPLY), vm.state.value.result)
        assertFalse(vm.state.value.sending)
        assertEquals(1, net.released)
    }

    @Test fun declinedJoinIsNoConnection() {
        net.joins = false
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        assertEquals(SetupResult.Failure(FailureReason.NO_CONNECTION), vm.state.value.result)
        assertEquals(1, net.released)
        net.joins = true; vm.send()
        assertEquals(Step.DONE, vm.state.value.step)
        assertEquals(2, net.released)
    }

    @Test fun unknownApProbeFalseIsNotACamera() {
        driver.probe = false
        results(unknown, home); val vm = vm()
        vm.selectAp(unknown); vm.next(); vm.selectTarget(home); vm.setPassword("password1"); vm.next(); vm.next()
        assertEquals(Step.SEND, vm.state.value.step)
        assertTrue(vm.state.value.notACamera)
        assertNull(driver.request)
        assertEquals(1, net.released)
    }

    @Test fun unknownApProbeTrueProceedsAsZiot() {
        results(unknown, home); val vm = vm()
        vm.selectAp(unknown); vm.next(); vm.selectTarget(home); vm.setPassword("password1"); vm.next(); vm.next()
        assertEquals(Step.DONE, vm.state.value.step)
        assertEquals(1, driver.probed)
        assertEquals(CameraFamily.ZIOT, vm.state.value.family)
        assertFalse(vm.state.value.notACamera)
    }

    @Test fun firstSuccessSavesDefaultServerOnlyWhenNone() {
        defaults.value = null
        results(ziot, home); val vm = vm(); vm.toServer()
        vm.setOtherServer("10.0.0.5:9000"); vm.next()
        assertEquals(ServerAddress("10.0.0.5", 9000), defaultSet)
        defaultSet = null; defaults.value = def
        val v2 = vm(); v2.toServer(); v2.chooseServer(ServerChoice.OTHER); v2.setOtherServer("10.0.0.5:9000"); v2.next()
        assertNull(defaultSet)
    }

    @Test fun defaultServerWriteFailureDoesNotBreakSuccess() {
        defaults.value = null; defaultFails = true
        results(ziot, home); val vm = vm(); vm.toServer()
        vm.setOtherServer("10.0.0.5:9000"); vm.next()
        assertEquals(Step.DONE, vm.state.value.step)
    }

    @Test fun enterpriseIsNotSelectable() {
        val eap = NearbyNetwork("Corp", 2412, true, Security.ENTERPRISE, -50)
        results(ziot, eap); val vm = vm()
        vm.selectTarget(eap); assertNull(vm.state.value.selectedTarget)
    }

    @Test fun transitionIsSelectable() {
        val t = NearbyNetwork("Mixed", 2412, true, Security.WPA2_WPA3, -50)
        results(ziot, t); val vm = vm()
        vm.selectTarget(t); assertEquals(t, vm.state.value.selectedTarget)
    }

    @Test fun vendorServerNeverBecomesDefault() {
        defaults.value = null
        results(ziot, home); val vm = vm(); vm.toServer(); vm.chooseServer(ServerChoice.VENDOR); vm.next()
        assertNull(defaultSet)
    }

    @Test fun saveUpsertsRecordWithNameFallback() {
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        vm.setName("   "); vm.setShape(CameraShape.DOME); vm.save()
        val r = saved.single()
        assertEquals(CameraRecord("880012345678", "Kamera 5678", CameraFamily.ZIOT, CameraShape.DOME, "MyHomeNet", "192.168.0.50:8882", 1234L, "ZIOTA_880012345678"), r)
        assertTrue(vm.state.value.saved)
    }

    @Test fun saveTrimsName() {
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        vm.setName("  Korytarz "); vm.save()
        assertEquals("Korytarz", saved.single().name)
    }

    @Test fun securityExceptionBecomesNoConnection() {
        driver.throwOnConfigure = SecurityException("no")
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        assertEquals(SetupResult.Failure(FailureReason.NO_CONNECTION), vm.state.value.result)
        assertFalse(vm.state.value.sending)
        assertEquals(1, net.released)
    }

    @Test fun backDuringSendCancelsAndReleases() {
        driver.hang = true
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        assertTrue(vm.state.value.sending)
        assertTrue(vm.back())
        assertEquals(Step.SERVER, vm.state.value.step)
        assertFalse(vm.state.value.sending)
        assertEquals(1, net.released)
    }

    @Test fun passwordIsRedactedInToString() {
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        assertFalse(vm.state.value.toString().contains("password1"))
        assertFalse(SetupRequest("a", "password1", def, 60).toString().contains("password1"))
    }

    @Test fun failingUpsertKeepsScreenWithError() {
        results(ziot, home); val vm = vm(); vm.toServer(); vm.next()
        upsertFails = true; vm.save()
        assertTrue(vm.state.value.saveFailed); assertFalse(vm.state.value.saved)
        upsertFails = false; vm.save()
        assertTrue(vm.state.value.saved); assertFalse(vm.state.value.saveFailed)
    }

    @Test fun restartFromGoesToStep() {
        driver.probe = false
        results(unknown, home); val vm = vm()
        vm.selectAp(unknown); vm.next(); vm.selectTarget(home); vm.setPassword("password1"); vm.next(); vm.next()
        vm.restartFrom(Step.FIND)
        assertEquals(Step.FIND, vm.state.value.step); assertFalse(vm.state.value.notACamera)
    }
}
