package com.lcars.media

import com.lcars.media.data.JsonFileStore
import com.lcars.media.data.LibraryRepository
import com.lcars.media.model.DeviceSettings
import com.lcars.media.sync.RemoteCommand
import com.lcars.media.sync.RemoteController
import com.lcars.media.sync.RemoteHandler
import com.lcars.media.sync.RemoteItem
import com.lcars.media.sync.RemotePlay
import com.lcars.media.sync.RemotePlayPlaylist
import com.lcars.media.sync.RemoteState
import com.lcars.media.sync.SyncEngine
import com.lcars.media.data.PlaylistRepository
import com.lcars.media.data.PodcastRepository
import com.lcars.media.data.PositionStore
import com.lcars.media.model.MediaItem
import com.lcars.media.model.Playlist
import com.lcars.media.player.PlaybackCoordinator
import com.lcars.media.sync.SyncServer
import com.lcars.media.sync.TransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Wires the shared pieces together. One instance per app process. */
class AppController(val platform: Platform, val scope: CoroutineScope) {
    val library = LibraryRepository(platform.library, scope)
    val playlists = PlaylistRepository(platform.storage, scope)
    private val positions = PositionStore(platform.storage, scope)
    val podcasts = PodcastRepository(platform.storage, platform, library, scope)
    val playback = PlaybackCoordinator(platform.player, positions, scope) { podcasts.markPlayed(it) }
    private val _alerts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Red-alert messages: failed links/transfers and playback errors. */
    val alerts: SharedFlow<String> = _alerts.asSharedFlow()
    fun raiseAlert(message: String) {
        _alerts.tryEmit(message)
    }

    val transfer = TransferManager(platform, library, playlists, scope) { raiseAlert(it) }
    // ── Device settings (remote control allowed, auto-sync on) ──
    private val settingsStore = JsonFileStore(platform.storage, "device_settings.json", DeviceSettings.serializer()) { DeviceSettings() }
    private val _settings = MutableStateFlow(DeviceSettings())
    val settings: StateFlow<DeviceSettings> = _settings.asStateFlow()
    fun updateSettings(change: (DeviceSettings) -> DeviceSettings) {
        _settings.value = change(_settings.value)
        scope.launch { settingsStore.save { _settings.value } }
    }

    val sync = SyncEngine(platform, library, playlists, settings, scope) { transfer.log(it) }
    val remote = RemoteController(scope)

    private val remoteHandler = object : RemoteHandler {
        override fun allowed() = _settings.value.allowRemoteControl

        override fun state(): RemoteState {
            val s = playback.state.value
            val cur = s.current
            return RemoteState(
                title = cur?.title.orEmpty(), artist = cur?.artist.orEmpty(), kind = cur?.kind,
                isPlaying = s.isPlaying, positionMs = s.positionMs, durationMs = s.durationMs, volume = s.volume,
                shuffle = s.shuffle, repeat = s.repeat, index = s.index, queueSize = s.queue.size,
            )
        }

        override fun command(cmd: RemoteCommand) {
            when (cmd.action) {
                "toggle" -> playback.toggle()
                "next" -> playback.next()
                "prev" -> playback.previous()
                "seek" -> playback.seekTo(cmd.value)
                "skip" -> playback.skip(cmd.value)
                "volume" -> playback.setVolume(cmd.value.toInt())
                "shuffle" -> playback.toggleShuffle()
                "repeat" -> playback.toggleRepeat()
            }
        }

        override fun library(): List<RemoteItem> = this@AppController.library.items.value
            .filterNot { it.location.startsWith("http") }
            .map { RemoteItem(it.id, it.title, it.artist, it.kind, it.durationMs) }

        override fun play(request: RemotePlay) {
            val byId = this@AppController.library.items.value.associateBy { it.id }
            playback.playList(request.ids.mapNotNull { byId[it] }, request.index)
        }

        override fun playPlaylist(request: RemotePlayPlaylist) {
            playlists.get(request.id)?.let { this@AppController.playPlaylist(it, request.shuffle) }
        }
    }

    private val server = SyncServer(platform, library, playlists, remoteHandler) { transfer.log(it) }

    val serverOnline: StateFlow<Boolean> get() = server.running

    private var started = false

    init {
        podcasts.inUse = { name -> playback.state.value.current?.fileName.equals(name, ignoreCase = true) }
    }

    fun start() {
        if (started) return
        started = true
        scope.launch {
            _settings.value = settingsStore.load()
            playlists.load()
            positions.load()
            podcasts.load()
            library.refreshNow()
            // Podcast schedule: new episodes when due, then expire old ones. Re-checked every 15 minutes.
            while (isActive) {
                podcasts.runScheduled(force = false)
                delay(15 * 60_000L)
            }
        }
        scope.launch(Dispatchers.Default) { server.start() }
        scope.launch {
            playback.state.map { it.error }.distinctUntilChanged().collect { if (it != null) raiseAlert("Playback error") }
        }
        platform.discovery.start(platform.deviceName, platform.serverPort)
        sync.start()
    }

    fun stop() {
        server.stop()
        platform.discovery.stop()
    }

    fun resolve(playlist: Playlist): List<MediaItem> = playlist.entries.mapNotNull { library.resolve(it) }

    fun playPlaylist(playlist: Playlist, shuffle: Boolean, startIndex: Int = 0) {
        val items = resolve(playlist)
        playback.playList(if (shuffle) items.shuffled() else items, if (shuffle) 0 else startIndex)
    }
}
