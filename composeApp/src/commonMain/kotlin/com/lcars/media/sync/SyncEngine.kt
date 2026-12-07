package com.lcars.media.sync

import com.lcars.media.Platform
import com.lcars.media.data.LibraryRepository
import com.lcars.media.data.PlaylistRepository
import com.lcars.media.model.DeviceSettings
import com.lcars.media.model.Playlist
import com.lcars.media.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncStatus(val running: Boolean = false, val lastRun: Long = 0, val devices: Int = 0, val changes: Int = 0, val message: String = "")

/**
 * Auto-sync: playlists marked "Auto-sync" are kept identical (media files included) on every LCARS
 * device on the network. The newest change wins: edits, renames and deletions all spread.
 * Runs every 2 minutes, a few seconds after a synced playlist changes, and on "Sync now".
 */
class SyncEngine(
    private val platform: Platform,
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val settings: StateFlow<DeviceSettings>,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
) {
    private val client = SyncClient()
    private val mutex = Mutex()

    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    fun start() {
        scope.launch {
            delay(20_000) // let discovery find the other devices first
            while (isActive) {
                if (settings.value.autoSync) runOnce()
                delay(120_000)
            }
        }
        scope.launch {
            playlists.playlists
                .map { list -> list.filter { it.sync }.associate { it.id to it.updatedAt } + playlists.tombstones.value }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest {
                    delay(5_000) // wait for a burst of edits to settle
                    if (settings.value.autoSync) runOnce()
                }
        }
    }

    fun syncNow() {
        scope.launch { runOnce() }
    }

    private suspend fun runOnce() = mutex.withLock {
        val devices = platform.discovery.devices.value
        val hasSynced = playlists.playlists.value.any { it.sync } || playlists.tombstones.value.isNotEmpty()
        _status.value = _status.value.copy(running = true)
        var changes = 0
        var failed = 0
        for (d in devices) {
            try {
                changes += syncWith(d)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                log("SYNC WITH ${d.name.uppercase()} FAILED: ${e.message}")
            }
        }
        _status.value = SyncStatus(
            running = false,
            lastRun = currentTimeMillis(),
            devices = devices.size,
            changes = changes,
            message = when {
                devices.isEmpty() -> "No other devices found"
                failed > 0 -> "$failed device(s) unreachable"
                !hasSynced && changes == 0 -> "No synced playlists yet"
                else -> "Up to date"
            },
        )
        if (changes > 0) log("SYNC COMPLETE: $changes CHANGE${if (changes == 1) "" else "S"} ACROSS ${devices.size} DEVICE${if (devices.size == 1) "" else "S"}")
    }

    private suspend fun syncWith(d: RemoteDevice): Int {
        val remote = client.playlists(d).associateBy { it.id }
        var changes = 0

        // Our synced playlists → compare with theirs.
        for (p in playlists.playlists.value.filter { it.sync }) {
            val r = remote[p.id]
            when {
                r == null -> { push(d, p); changes++ }
                r.deleted && r.updatedAt >= p.updatedAt -> {
                    if (playlists.applyRemoteDelete(p.id, r.updatedAt)) {
                        log("SYNC: ${p.name.uppercase()} DELETED (FROM ${d.name.uppercase()})")
                        changes++
                    }
                }
                r.updatedAt < p.updatedAt -> { push(d, p); changes++ }
                r.updatedAt > p.updatedAt -> { pull(d, r.id); changes++ }
            }
        }

        // Their synced playlists we don't have.
        for (r in remote.values.filter { it.sync && !it.deleted && playlists.get(it.id) == null }) {
            val deletedHere = playlists.tombstones.value[r.id]
            if (deletedHere != null && deletedHere >= r.updatedAt) {
                client.deletePlaylist(d, r.id, deletedHere)
                log("SYNC: ${r.name.uppercase()} DELETED ON ${d.name.uppercase()}")
            } else {
                pull(d, r.id)
            }
            changes++
        }
        return changes
    }

    private suspend fun push(d: RemoteDevice, playlist: Playlist) {
        val missing = client.missing(d, playlist.entries).toSet()
        playlist.entries.filter { it.key in missing }.distinctBy { it.key }.forEach { entry ->
            val item = library.resolve(entry) ?: return@forEach
            client.upload(d, entry, item, platform.mediaFiles) {}
        }
        client.sendPlaylist(d, playlist)
        log("SYNC: ${playlist.name.uppercase()} → ${d.name.uppercase()}")
    }

    private suspend fun pull(d: RemoteDevice, id: String) {
        val playlist = client.playlist(d, id)
        playlist.entries.filter { library.resolve(it) == null }.distinctBy { it.key }.forEach { entry ->
            client.download(d, entry) { channel -> library.add(platform.mediaFiles.save(entry, channel)) }
        }
        playlists.upsert(playlist)
        log("SYNC: ${playlist.name.uppercase()} ← ${d.name.uppercase()}")
    }
}
