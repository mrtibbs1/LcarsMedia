package com.lcars.media

import com.lcars.media.data.LibraryRepository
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Wires the shared pieces together. One instance per app process. */
class AppController(val platform: Platform, val scope: CoroutineScope) {
    val library = LibraryRepository(platform.library, scope)
    val playlists = PlaylistRepository(platform.storage, scope)
    private val positions = PositionStore(platform.storage, scope)
    val playback = PlaybackCoordinator(platform.player, positions, scope)
    val podcasts = PodcastRepository(platform.storage, platform.mediaFiles, library, scope)
    val transfer = TransferManager(platform, library, playlists, scope)
    private val server = SyncServer(platform, library, playlists) { transfer.log(it) }

    val serverOnline: StateFlow<Boolean> get() = server.running

    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            playlists.load()
            positions.load()
            podcasts.load()
            library.refreshNow()
        }
        scope.launch(Dispatchers.Default) { server.start() }
        platform.discovery.start(platform.deviceName, platform.serverPort)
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
