package com.lcars.media.data

import com.lcars.media.TextStorage
import com.lcars.media.model.MediaItem
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PlaylistType
import com.lcars.media.model.toEntry
import com.lcars.media.util.currentTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.lcars.media.sync.PlaylistSummary
import com.lcars.media.sync.summary
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class PlaylistRepository(storage: TextStorage, private val scope: CoroutineScope) {
    private val store = JsonFileStore(storage, "playlists.json", ListSerializer(Playlist.serializer())) { emptyList() }

    private val tombStore = JsonFileStore(
        storage, "playlist_tombstones.json", MapSerializer(String.serializer(), Long.serializer()),
    ) { emptyMap() }

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    /** id -> when a synced playlist was deleted here. */
    private val _tombstones = MutableStateFlow<Map<String, Long>>(emptyMap())
    val tombstones: StateFlow<Map<String, Long>> = _tombstones.asStateFlow()

    suspend fun load() {
        _playlists.value = store.load()
        _tombstones.value = tombStore.load()
    }

    /** Playlists plus deletion records, as other devices see them. */
    fun summaries(): List<PlaylistSummary> =
        _playlists.value.map { it.summary() } +
            _tombstones.value.map { (id, at) -> PlaylistSummary(id, "", PlaylistType.AUDIO, 0, 0, at, sync = true, deleted = true) }

    fun setSync(id: String, on: Boolean) = mutate(id) { it.copy(sync = on) }

    /** Another device deleted this synced playlist at [at]: remove it unless it was changed here since. */
    fun applyRemoteDelete(id: String, at: Long): Boolean {
        val existing = get(id) ?: return false
        if (existing.updatedAt > at) return false
        _playlists.update { list -> list.filterNot { it.id == id } }
        _tombstones.update { it + (id to at) }
        persist()
        persistTombs()
        return true
    }

    fun get(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    fun create(name: String, type: PlaylistType, items: List<MediaItem> = emptyList()): Playlist =
        createFromEntries(name, type, items.map { it.toEntry() })

    /** New playlist from the drag-and-drop builder, in the order arranged there. */
    @OptIn(ExperimentalUuidApi::class)
    fun createFromEntries(name: String, type: PlaylistType, entries: List<PlaylistEntry>): Playlist {
        val playlist = Playlist(
            id = Uuid.random().toString(),
            name = name.trim().ifBlank { "Untitled" },
            type = type,
            entries = entries.distinctBy { it.key },
            updatedAt = currentTimeMillis(),
        )
        _playlists.update { it + playlist }
        persist()
        return playlist
    }

    /** Replace a playlist's name and contents (the builder's Save on an existing playlist). */
    fun setContents(id: String, name: String, entries: List<PlaylistEntry>) = mutate(id) {
        it.copy(name = name.trim().ifBlank { it.name }, entries = entries.distinctBy { e -> e.key })
    }

    fun rename(id: String, name: String) = mutate(id) { it.copy(name = name.trim().ifBlank { it.name }) }

    fun delete(id: String) {
        val existing = get(id)
        _playlists.update { list -> list.filterNot { it.id == id } }
        if (existing?.sync == true) {
            _tombstones.update { it + (id to currentTimeMillis()) }
            persistTombs()
        }
        persist()
    }

    fun addItems(id: String, items: List<MediaItem>) = mutate(id) { p ->
        val existing = p.entries.map { it.key }.toSet()
        p.copy(entries = p.entries + items.map { it.toEntry() }.filter { it.key !in existing }.distinctBy { it.key })
    }

    fun removeAt(id: String, index: Int) = mutate(id) { p ->
        p.copy(entries = p.entries.filterIndexed { i, _ -> i != index })
    }

    fun move(id: String, from: Int, to: Int) = mutate(id) { p ->
        if (from !in p.entries.indices || to !in p.entries.indices) p
        else p.copy(entries = p.entries.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Insert or replace (used when a playlist arrives from another device). Keeps its timestamp. */
    fun upsert(playlist: Playlist) {
        _playlists.update { list ->
            if (list.any { it.id == playlist.id }) list.map { if (it.id == playlist.id) playlist else it }
            else list + playlist
        }
        if (_tombstones.value.containsKey(playlist.id)) {
            _tombstones.update { it - playlist.id }
            persistTombs()
        }
        persist()
    }

    private fun mutate(id: String, change: (Playlist) -> Playlist) {
        _playlists.update { list ->
            list.map { if (it.id == id) change(it).copy(updatedAt = currentTimeMillis()) else it }
        }
        persist()
    }

    private fun persist() {
        scope.launch { store.save { _playlists.value } }
    }

    private fun persistTombs() {
        scope.launch { tombStore.save { _tombstones.value } }
    }
}
