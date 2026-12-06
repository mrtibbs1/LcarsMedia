package com.lcars.media.data

import com.lcars.media.TextStorage
import com.lcars.media.model.LcarsJson
import com.lcars.media.util.currentTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** A JSON file holding one value. Writes are serialized and always store the latest snapshot. */
class JsonFileStore<T>(
    private val storage: TextStorage,
    private val name: String,
    private val serializer: KSerializer<T>,
    private val default: () -> T,
) {
    private val mutex = Mutex()

    suspend fun load(): T = try {
        storage.read(name)?.let { LcarsJson.decodeFromString(serializer, it) } ?: default()
    } catch (e: Exception) {
        default()
    }

    suspend fun save(snapshot: () -> T) = mutex.withLock {
        storage.write(name, LcarsJson.encodeToString(serializer, snapshot()))
    }
}

/** Remembers where you stopped in each podcast episode and audiobook. */
class PositionStore(storage: TextStorage, private val scope: CoroutineScope) {
    private val store = JsonFileStore(
        storage, "positions.json", MapSerializer(String.serializer(), Long.serializer()),
    ) { emptyMap() }
    private var map = mutableMapOf<String, Long>()
    private var lastSave = 0L

    suspend fun load() {
        map = store.load().toMutableMap()
    }

    fun resumePoint(key: String): Long = map[key] ?: 0L

    fun record(key: String, positionMs: Long, durationMs: Long) {
        if (positionMs < 5_000) return
        // Finished (within the last 20 s): start from the beginning next time.
        if (durationMs > 0 && positionMs > durationMs - 20_000) map.remove(key) else map[key] = positionMs
        val now = currentTimeMillis()
        if (now - lastSave > 10_000) {
            lastSave = now
            scope.launch { store.save { map.toMap() } }
        }
    }
}
