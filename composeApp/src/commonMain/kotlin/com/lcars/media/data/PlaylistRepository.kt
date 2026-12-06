package com.lcars.media.data

import com.lcars.media.TextStorage
import com.lcars.media.model.MediaItem
import com.lcars.media.model.Playlist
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
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class PlaylistRepository(storage: TextStorage, private val scope: CoroutineScope) {
    private val store = JsonFileStore(storage, "playlists.json", ListSerializer(Playlist.serializer())) { emptyList() }

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    suspend fun load() {
        _playlists.value = store.load()
    }

    fun get(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    @OptIn(ExperimentalUuidApi::class)
    fun create(name: String, type: PlaylistType, items: List<MediaItem> = emptyList()): Playlist {
        val playlist = Playlist(
            id = Uuid.random().toString(),
            name = name.trim().ifBlank { "Untitled" },
            type = type,
            entries = items.map { it.toEntry() }.distinctBy { it.key },
            updatedAt = currentTimeMillis(),
        )
        _playlists.update { it + playlist }
        persist()
        return playlist
    }

    fun rename(id: String, name: String) = mutate(id) { it.copy(name = name.trim().ifBlank { it.name }) }

    fun delete(id: String) {
        _playlists.update { list -> list.filterNot { it.id == id } }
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

    /** Insert or replace (used when a playlist arrives from another device). */
    fun upsert(playlist: Playlist) {
        _playlists.update { list ->
            if (list.any { it.id == playlist.id }) list.map { if (it.id == playlist.id) playlist else it }
            else list + playlist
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
}
