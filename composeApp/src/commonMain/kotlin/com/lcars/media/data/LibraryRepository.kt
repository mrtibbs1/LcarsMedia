package com.lcars.media.data

import com.lcars.media.MediaLibrary
import com.lcars.media.model.MediaItem
import com.lcars.media.model.PlaylistEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LibraryRepository(private val source: MediaLibrary, private val scope: CoroutineScope) {
    private val _items = MutableStateFlow<List<MediaItem>>(emptyList())
    val items: StateFlow<List<MediaItem>> = _items.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** Every folder in the library: scanned folders (empty ones included) plus the folders of all items. */
    private val _allFolders = MutableStateFlow<List<String>>(emptyList())
    val allFolders: StateFlow<List<String>> = _allFolders.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var rescanRequested = false

    val canManageFolders: Boolean get() = source.canManageFolders
    fun folders(): List<String> = source.folders()

    fun refresh() {
        scope.launch { refreshNow() }
    }

    suspend fun refreshNow() {
        if (_scanning.value) {
            rescanRequested = true
            return
        }
        _scanning.value = true
        try {
            do {
                rescanRequested = false
                try {
                    val scanned = sort(source.scan())
                    _items.value = scanned
                    _allFolders.value = (source.scannedFolders() + scanned.map { it.folder })
                        .map { it.trim('/') }
                        .filter { it.isNotBlank() }
                        .distinct()
                    _error.value = null
                } catch (e: Exception) {
                    _error.value = e.message ?: "Scan failed"
                }
            } while (rescanRequested)
        } finally {
            _scanning.value = false
        }
    }

    suspend fun addFolder(): Boolean {
        val added = source.pickAndAddFolder()
        if (added) refresh()
        return added
    }

    fun removeFolder(path: String) {
        source.removeFolder(path)
        refresh()
    }

    /** Adds a file that just arrived (transfer or podcast download) without a full rescan. */
    fun add(item: MediaItem) {
        _items.update { list -> sort(list.filterNot { it.id == item.id || it.key == item.key } + item) }
    }

    fun remove(item: MediaItem) {
        _items.update { list -> list.filterNot { it.id == item.id } }
    }

    fun find(key: String): MediaItem? = index().byKey[key]

    /** Matches a portable playlist entry to a local file: exact key first, then file name. */
    fun resolve(entry: PlaylistEntry): MediaItem? {
        val idx = index()
        return idx.byKey[entry.key] ?: idx.byName[entry.fileName.lowercase()]
    }

    private class Index(val source: List<MediaItem>) {
        val byKey = source.associateBy { it.key }
        val byName = source.associateBy { it.fileName.lowercase() }
    }

    private var cached: Index? = null

    private fun index(): Index {
        val list = _items.value
        val current = cached
        if (current != null && current.source === list) return current
        return Index(list).also { cached = it }
    }

    private fun sort(list: List<MediaItem>) = list.sortedWith(
        compareBy<MediaItem>({ it.kind.ordinal }, { it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }),
    )
}
