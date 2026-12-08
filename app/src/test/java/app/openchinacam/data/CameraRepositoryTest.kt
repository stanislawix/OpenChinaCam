package app.openchinacam.data

import app.openchinacam.driver.CameraFamily
import app.openchinacam.driver.CameraShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CameraRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun rec(uid: String, at: Long, name: String = uid) =
        CameraRecord(uid, name, CameraFamily.ZIOT, CameraShape.BULB, "home", "srv", at, "ZIOTA_$uid")

    private fun repo(file: java.io.File, job: Job) =
        CameraRepository(file, CoroutineScope(UnconfinedTestDispatcher() + job))

    @Test fun newestFirst() = runTest {
        val r = repo(tmp.newFile(), Job())
        r.upsert(rec("a", 1)); r.upsert(rec("b", 2))
        assertEquals(listOf("b", "a"), r.cameras.first().map { it.uid })
    }

    @Test fun upsertReplacesByUid() = runTest {
        val r = repo(tmp.newFile(), Job())
        r.upsert(rec("a", 1)); r.upsert(rec("a", 1, "new"))
        assertEquals(listOf("new"), r.cameras.first().map { it.name })
    }

    @Test fun updateChangesOnlyThatCameraAndOldRecordsGetDefaultGain() = runTest {
        val f = tmp.newFile()
        f.writeText("""[{"uid":"a","name":"a","family":"ZIOT","shape":"BULB","ssid":"home","server":"srv","configuredAtEpochMs":1,"apName":"ZIOTA_a"}]""")
        val r = repo(f, Job())
        assertEquals(listOf(DEFAULT_TALK_GAIN), r.cameras.first().map { it.talkGain })
        r.upsert(rec("b", 2))
        r.update("a") { it.copy(talkGain = 10) }
        assertEquals(mapOf("b" to DEFAULT_TALK_GAIN, "a" to 10), r.cameras.first().associate { it.uid to it.talkGain })
    }

    @Test fun removeReturnsRecordAndShrinks() = runTest {
        val r = repo(tmp.newFile(), Job())
        r.upsert(rec("a", 1))
        assertEquals(rec("a", 1), r.remove("a"))
        assertEquals(emptyList<CameraRecord>(), r.cameras.first())
        assertNull(r.remove("a"))
    }

    @Test fun restoreGoesBackToDatePosition() = runTest {
        val r = repo(tmp.newFile(), Job())
        r.upsert(rec("a", 1)); r.upsert(rec("b", 2)); r.upsert(rec("c", 3))
        val b = r.remove("b")!!
        r.restore(b)
        assertEquals(listOf("c", "b", "a"), r.cameras.first().map { it.uid })
    }

    @Test fun restoreOfExistingUidKeepsNewer() = runTest {
        val r = repo(tmp.newFile(), Job())
        r.upsert(rec("a", 1))
        val old = r.remove("a")!!
        r.upsert(rec("a", 5, "readded"))
        r.restore(old)
        assertEquals(listOf("readded"), r.cameras.first().map { it.name })
        // and the other way: older in store, newer restored
        r.remove("a"); r.upsert(rec("a", 1, "older"))
        r.restore(rec("a", 9, "newer"))
        assertEquals(listOf("newer"), r.cameras.first().map { it.name })
    }

    @Test fun doubleRestoreNeverDuplicates() = runTest {
        val r = repo(tmp.newFile(), Job())
        r.upsert(rec("a", 1)); r.upsert(rec("b", 2))
        val a = r.remove("a")!!; val b = r.remove("b")!!
        r.restore(a); r.restore(a); r.restore(b)
        assertEquals(listOf("b", "a"), r.cameras.first().map { it.uid })
    }

    @Test fun persistsAcrossInstances() = runTest {
        val f = tmp.newFile(); val job = Job()
        repo(f, job).upsert(rec("a", 1))
        job.cancel()
        assertEquals(listOf("a"), repo(f, Job()).cameras.first().map { it.uid })
    }

    @Test fun corruptedFileGivesEmptyList() = runTest {
        val f = tmp.newFile().apply { writeText("{not json") }
        assertEquals(emptyList<CameraRecord>(), repo(f, Job()).cameras.first())
    }

    @Test fun concurrentRestoreRemoveUpsertNeverDuplicates() = runTest {
        val job = Job()
        val r = CameraRepository(tmp.newFile(), CoroutineScope(Dispatchers.Default + job))
        val a = rec("a", 1)
        r.upsert(a); r.upsert(rec("b", 2))
        val removed = r.remove("a")!!
        withContext(Dispatchers.Default) {
            listOf(
                async { r.restore(removed) }, async { r.restore(removed) },
                async { r.remove("b") }, async { r.upsert(rec("c", 3)) }, async { r.restore(removed) },
            ).awaitAll()
        }
        val uids = r.cameras.first().map { it.uid }
        assertEquals(uids.distinct(), uids)
        assertEquals(1, uids.count { it == "a" })
        assertNull(r.remove("zzz"))
        assertEquals(a, r.remove("a"))
        assertNull(r.remove("a"))
        job.cancel()
    }

    private val good = """{"uid":"g","name":"g","family":"ZIOT","shape":"BULB","ssid":"s","server":"x","configuredAtEpochMs":1,"apName":"ap"}"""

    @Test fun unknownEnumDropsOnlyThatRecord() = runTest {
        val bad = good.replace("\"g\"", "\"f\"").replace("ZIOT", "FUTURE_BRAND")
        val f = tmp.newFile().apply { writeText("[$good,$bad]") }
        assertEquals(listOf("g"), repo(f, Job()).cameras.first().map { it.uid })
    }

    @Test fun unknownFieldIsIgnored() = runTest {
        val f = tmp.newFile().apply { writeText("[${good.dropLast(1)},\"extra\":42}]") }
        assertEquals(listOf("g"), repo(f, Job()).cameras.first().map { it.uid })
    }
}
