package app.openchinacam.ui.cameras

import app.openchinacam.data.CameraRecord
import app.openchinacam.data.CameraRepository
import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import app.openchinacam.setup.ServerAddress
import app.openchinacam.setup.VENDOR_SERVER
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CamerasViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val def = ServerAddress("192.168.0.50", 8882)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun rec(uid: String, at: Long, server: String = def.toString(), shape: CameraShape = CameraShape.BULB) =
        CameraRecord(uid, uid, CameraFamily.ZIOT, shape, "home", server, at, "ZIOTA_$uid")

    private suspend fun vm(vararg r: CameraRecord, default: ServerAddress? = def): CamerasViewModel {
        val repo = CameraRepository(tmp.newFile(), CoroutineScope(dispatcher + Job()))
        r.forEach { repo.upsert(it) }
        return CamerasViewModel(repo, MutableStateFlow(default))
    }

    @Test fun removeSetsLastRemovedAndShrinks() = runTest {
        val vm = vm(rec("a", 1), rec("b", 2))
        vm.remove("a")
        assertEquals(listOf("b"), vm.state.value.cameras.map { it.uid })
        assertEquals("a", vm.state.value.lastRemoved?.uid)
    }

    @Test fun undoRestores() = runTest {
        val vm = vm(rec("a", 1))
        vm.remove("a"); vm.undoRemove()
        assertEquals(listOf("a"), vm.state.value.cameras.map { it.uid })
        assertNull(vm.state.value.lastRemoved)
    }

    @Test fun undoRestoresOnlyLast() = runTest {
        val vm = vm(rec("a", 1), rec("b", 2))
        vm.remove("a"); vm.remove("b"); vm.undoRemove()
        assertEquals(listOf("b"), vm.state.value.cameras.map { it.uid })
    }

    @Test fun undoExpiresAfterFiveSeconds() = runTest {
        val vm = vm(rec("a", 1))
        vm.remove("a")
        advanceTimeBy(4_900); runCurrent()
        assertEquals("a", vm.state.value.lastRemoved?.uid)
        advanceTimeBy(200); runCurrent()
        assertNull(vm.state.value.lastRemoved)
    }

    @Test fun olderTimerDoesNotClearNewerRemoval() = runTest {
        val vm = vm(rec("a", 1), rec("b", 2))
        vm.remove("a"); advanceTimeBy(3_000); vm.remove("b")
        advanceTimeBy(3_000); runCurrent()
        assertEquals("b", vm.state.value.lastRemoved?.uid)
    }

    @Test fun absentDefaultServer() = runTest {
        assertNull(vm(default = null).state.value.defaultServer)
    }

    @Test fun subtitleShapeOnly() =
        assertEquals(RowSubtitle(CameraShape.BULB, false, null), rowSubtitle(rec("a", 1), def))

    @Test fun subtitleVendor() =
        assertEquals(RowSubtitle(CameraShape.CUBE, true, null), rowSubtitle(rec("a", 1, VENDOR_SERVER.toString(), CameraShape.CUBE), def))

    @Test fun subtitleOtherServer() =
        assertEquals(RowSubtitle(CameraShape.BULLET, false, "10.0.0.1:1"), rowSubtitle(rec("a", 1, "10.0.0.1:1", CameraShape.BULLET), def))

    @Test fun subtitleNoDefaultMeansNoOtherServer() =
        assertEquals(RowSubtitle(CameraShape.DOME, false, null), rowSubtitle(rec("a", 1, "10.0.0.1:1", CameraShape.DOME), null))

    private val zone = ZoneId.of("Europe/Warsaw")
    private val now = Instant.parse("2026-12-07T11:30:00Z") // 12:30 local
    private fun ms(s: String) = Instant.parse(s).toEpochMilli()

    @Test fun listDateToday() = assertEquals(ListDate.Today("12:27"), formatListDate(ms("2026-12-07T11:27:00Z"), now, zone))
    @Test fun listDateOlder() {
        assertEquals(ListDate.Day("3 gru"), formatListDate(ms("2026-12-03T17:05:00Z"), now, zone))
        assertEquals(ListDate.Day("28 lis"), formatListDate(ms("2026-11-28T10:00:00Z"), now, zone))
    }
    @Test fun detailDate() = assertEquals("7 grudnia 2026, 12:27", formatDetailDate(ms("2026-12-07T11:27:00Z"), zone))
}
