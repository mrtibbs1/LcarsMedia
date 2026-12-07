package com.lcars.media.sync

import com.lcars.media.Platform
import com.lcars.media.data.LibraryRepository
import com.lcars.media.data.PlaylistRepository
import com.lcars.media.model.MediaItem
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TransferState(
    val active: Boolean = false,
    val stage: String = "STANDING BY",
    val fileName: String = "",
    val fileIndex: Int = 0,
    val fileCount: Int = 0,
    val bytesDone: Long = 0,
    val bytesTotal: Long = 0,
    val log: List<String> = emptyList(),
)

/** Links to another device and moves playlists (and optionally their media files) both ways. */
class TransferManager(
    private val platform: Platform,
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val scope: CoroutineScope,
    private val onAlert: (String) -> Unit = {},
) {
    private val client = SyncClient()

    private val _state = MutableStateFlow(TransferState())
    val state: StateFlow<TransferState> = _state.asStateFlow()

    private val _linked = MutableStateFlow<RemoteDevice?>(null)
    val linked: StateFlow<RemoteDevice?> = _linked.asStateFlow()

    private val _remoteInfo = MutableStateFlow<DeviceInfo?>(null)
    val remoteInfo: StateFlow<DeviceInfo?> = _remoteInfo.asStateFlow()

    private val _remotePlaylists = MutableStateFlow<List<PlaylistSummary>>(emptyList())
    val remotePlaylists: StateFlow<List<PlaylistSummary>> = _remotePlaylists.asStateFlow()

    private val _connecting = MutableStateFlow(false)
    val connecting: StateFlow<Boolean> = _connecting.asStateFlow()

    private var logCounter = 0
    private var doneBefore = 0L

    fun log(message: String) {
        _state.update {
            logCounter++
            it.copy(log = (it.log + "${logCounter.toString().padStart(4, '0')}  $message").takeLast(60))
        }
    }

    fun connect(device: RemoteDevice) {
        scope.launch { doConnect(device, attempts = 2) }
    }

    fun connectManual(input: String) {
        val text = input.trim().removePrefix("http://").trimEnd('/')
        if (text.isBlank()) return
        val host = text.substringBefore(':')
        val port = text.substringAfter(':', "").toIntOrNull() ?: platform.serverPort
        connect(RemoteDevice(host, host, port, Via.MANUAL))
    }

    fun connectUsb() {
        val usb = platform.usb ?: return
        scope.launch {
            _connecting.value = true
            log("ESTABLISHING USB LINK")
            try {
                val device = usb.connect()
                doConnect(device, attempts = 8)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("USB LINK FAILED: ${e.message}")
                onAlert("USB link failed")
            } finally {
                _connecting.value = false
            }
        }
    }

    private suspend fun doConnect(device: RemoteDevice, attempts: Int) {
        _connecting.value = true
        var last: Exception? = null
        try {
            repeat(attempts) { attempt ->
                try {
                    val info = client.info(device)
                    _remoteInfo.value = info
                    _linked.value = device.copy(name = info.name)
                    log("LINKED TO ${info.name.uppercase()} (${info.platform.uppercase()}) VIA ${device.via.label}")
                    refreshRemote()
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    last = e
                    if (attempt < attempts - 1) delay(1_000)
                }
            }
            log("UNABLE TO LINK ${device.host}:${device.port} — ${last?.message ?: "no response"}")
            onAlert("Link failed")
        } finally {
            _connecting.value = false
        }
    }

    fun disconnect() {
        _linked.value = null
        _remoteInfo.value = null
        _remotePlaylists.value = emptyList()
        log("LINK CLOSED")
    }

    fun refreshRemote() {
        val device = _linked.value ?: return
        scope.launch {
            try {
                _remotePlaylists.value = client.playlists(device)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("PLAYLIST QUERY FAILED: ${e.message}")
            }
        }
    }

    /** Pull a playlist from the linked device; copies any files this device is missing. */
    fun receive(summary: PlaylistSummary, includeMedia: Boolean) = runTransfer("RECEIVING ${summary.name}") { d ->
        val playlist = client.playlist(d, summary.id)
        if (includeMedia) {
            val missing = playlist.entries.filter { library.resolve(it) == null }.distinctBy { it.key }
            begin(missing)
            missing.forEachIndexed { i, entry ->
                step(i, entry)
                client.download(d, entry) { channel ->
                    val item = platform.mediaFiles.save(entry, channel) { progress(it) }
                    library.add(item)
                }
                finish(entry)
            }
        }
        playlists.upsert(playlist) // keeps its timestamp, so auto-sync sees the same version on both sides
        log("PLAYLIST ${playlist.name.uppercase()} STORED (${playlist.entries.size} ITEMS)")
    }

    /** Push a local playlist to the linked device; sends only the files it does not have yet. */
    fun send(playlist: Playlist, includeMedia: Boolean) = runTransfer("SENDING ${playlist.name}") { d ->
        pushTo(d, playlist, includeMedia)
        refreshRemote()
    }

    /** Push a playlist to every LCARS device found on the network, one after another. */
    fun sendToAll(playlist: Playlist, includeMedia: Boolean) {
        val devices = platform.discovery.devices.value
        if (devices.isEmpty()) return log("NO OTHER DEVICES FOUND ON THIS NETWORK")
        if (_state.value.active) return
        scope.launch {
            _state.update {
                it.copy(active = true, stage = "SENDING ${playlist.name.uppercase()} TO ${devices.size} DEVICES", fileName = "", fileIndex = 0, fileCount = 0, bytesDone = 0, bytesTotal = 0)
            }
            log("SEND TO ALL: ${playlist.name.uppercase()} → ${devices.size} DEVICES")
            var delivered = 0
            try {
                for (d in devices) {
                    _state.update { it.copy(stage = "SENDING TO ${d.name.uppercase()} (${delivered + 1} OF ${devices.size})") }
                    try {
                        pushTo(d, playlist, includeMedia)
                        delivered++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("FAILED ON ${d.name.uppercase()}: ${e.message}")
                    }
                }
                _state.update { it.copy(stage = "DELIVERED TO $delivered OF ${devices.size} DEVICES") }
                if (delivered < devices.size) onAlert("Send to all incomplete")
            } finally {
                _state.update { it.copy(active = false) }
            }
        }
    }

    private suspend fun pushTo(d: RemoteDevice, playlist: Playlist, includeMedia: Boolean) {
        if (includeMedia) {
            val missingKeys = client.missing(d, playlist.entries).toSet()
            val toSend = mutableListOf<Pair<PlaylistEntry, MediaItem>>()
            playlist.entries.filter { it.key in missingKeys }.distinctBy { it.key }.forEach { entry ->
                val item = library.resolve(entry)
                if (item == null) log("NOT ON THIS DEVICE: ${entry.title.uppercase()}") else toSend += entry to item
            }
            begin(toSend.map { it.first })
            toSend.forEachIndexed { i, (entry, item) ->
                step(i, entry)
                client.upload(d, entry, item, platform.mediaFiles) { progress(it) }
                finish(entry)
            }
        }
        client.sendPlaylist(d, playlist)
        log("PLAYLIST ${playlist.name.uppercase()} DELIVERED TO ${d.name.uppercase()}")
    }

    private fun runTransfer(title: String, block: suspend (RemoteDevice) -> Unit) {
        val device = _linked.value ?: return log("NO DEVICE LINKED")
        if (_state.value.active) return
        scope.launch {
            _state.update {
                it.copy(active = true, stage = title.uppercase(), fileName = "", fileIndex = 0, fileCount = 0, bytesDone = 0, bytesTotal = 0)
            }
            log(title.uppercase())
            try {
                block(device)
                _state.update { it.copy(stage = "TRANSFER COMPLETE") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("TRANSFER FAILED: ${e.message}")
                onAlert("Transfer failed")
                _state.update { it.copy(stage = "TRANSFER FAILED") }
            } finally {
                _state.update { it.copy(active = false) }
            }
        }
    }

    private fun begin(entries: List<PlaylistEntry>) {
        doneBefore = 0
        _state.update { it.copy(fileCount = entries.size, bytesTotal = entries.sumOf { e -> e.sizeBytes }, bytesDone = 0) }
        if (entries.isEmpty()) log("ALL MEDIA ALREADY PRESENT ON TARGET")
    }

    private fun step(index: Int, entry: PlaylistEntry) {
        _state.update { it.copy(fileIndex = index + 1, fileName = entry.title) }
    }

    private fun progress(fileBytes: Long) {
        val total = doneBefore + fileBytes
        _state.update { it.copy(bytesDone = total) }
    }

    private fun finish(entry: PlaylistEntry) {
        doneBefore += entry.sizeBytes
        _state.update { it.copy(bytesDone = doneBefore) }
    }
}
