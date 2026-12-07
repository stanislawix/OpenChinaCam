package app.openchinacam.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private object CameraListSerializer : Serializer<List<CameraRecord>> {
    private val ser = ListSerializer(CameraRecord.serializer())
    override val defaultValue: List<CameraRecord> = emptyList()

    // Corrupt/unknown content -> empty list instead of a crash.
    override suspend fun readFrom(input: InputStream): List<CameraRecord> =
        try {
            Json.decodeFromString(ser, input.readBytes().decodeToString())
        } catch (e: SerializationException) {
            defaultValue
        } catch (e: IllegalArgumentException) {
            defaultValue
        }

    override suspend fun writeTo(t: List<CameraRecord>, output: OutputStream) =
        output.write(Json.encodeToString(ser, t).encodeToByteArray())
}

class CameraRepository(file: File, scope: CoroutineScope) {
    private val store: DataStore<List<CameraRecord>> =
        DataStoreFactory.create(CameraListSerializer, produceFile = { file }, scope = scope)

    val cameras: Flow<List<CameraRecord>> = store.data

    // All mutations go through updateData, which is serialized, so racing remove/restore cannot duplicate.
    private suspend fun put(r: CameraRecord, keepNewer: Boolean) {
        store.updateData { list ->
            val old = list.firstOrNull { it.uid == r.uid }
            if (keepNewer && old != null && old.configuredAtEpochMs >= r.configuredAtEpochMs) list
            else (list.filter { it.uid != r.uid } + r).sortedByDescending { it.configuredAtEpochMs }
        }
    }

    suspend fun upsert(r: CameraRecord) = put(r, keepNewer = false)

    suspend fun restore(r: CameraRecord) = put(r, keepNewer = true)

    suspend fun remove(uid: String): CameraRecord? {
        var removed: CameraRecord? = null
        store.updateData { list ->
            removed = list.firstOrNull { it.uid == uid }
            list.filter { it.uid != uid }
        }
        return removed
    }
}
