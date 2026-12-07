package com.lcars.media.sync

import com.lcars.media.Platform
import com.lcars.media.data.LibraryRepository
import com.lcars.media.data.PlaylistRepository
import com.lcars.media.model.LcarsJson
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The HTTP endpoint other devices talk to. Runs on both Android and Windows. */
class SyncServer(
    private val platform: Platform,
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val remote: RemoteHandler,
    private val onEvent: (String) -> Unit,
) {
    private var server: EmbeddedServer<*, *>? = null
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    fun start() {
        if (server != null) return
        try {
            server = embeddedServer(CIO, port = platform.serverPort, host = "0.0.0.0") { module() }
                .start(wait = false)
            _running.value = true
        } catch (e: Exception) {
            onEvent("SYNC SERVER OFFLINE: ${e.message}")
        }
    }

    fun stop() {
        server?.stop(500, 1000)
        server = null
        _running.value = false
    }

    private fun Application.module() {
        install(ContentNegotiation) { json(LcarsJson) }
        routing {
            get("/lcars/info") {
                call.respond(DeviceInfo(platform.deviceName, platform.platformName, platform.appVersion))
            }
            get("/lcars/playlists") {
                call.respond(playlists.summaries())
            }
            get("/lcars/playlists/{id}") {
                val playlist = playlists.get(call.parameters["id"].orEmpty())
                if (playlist == null) call.respond(HttpStatusCode.NotFound, "Playlist not found")
                else call.respond(playlist)
            }
            get("/lcars/media") {
                val key = call.request.queryParameters["key"].orEmpty()
                val name = key.substringBeforeLast('|')
                val item = library.find(key) ?: library.items.value.firstOrNull { it.fileName.lowercase() == name }
                if (item == null) {
                    call.respond(HttpStatusCode.NotFound, "Media not found")
                    return@get
                }
                onEvent("SENDING ${item.title.uppercase()}")
                call.respondBytesWriter(contentType = ContentType.Application.OctetStream) {
                    platform.mediaFiles.copyTo(item, this)
                }
            }
            post("/lcars/import/missing") {
                val request = call.receive<EntryList>()
                val missing = request.entries.filter { library.resolve(it) == null }.map { it.key }.distinct()
                call.respond(KeyList(missing))
            }
            post("/lcars/import/media") {
                val raw = call.request.queryParameters["entry"].orEmpty()
                val entry = LcarsJson.decodeFromString(PlaylistEntry.serializer(), raw)
                onEvent("RECEIVING ${entry.title.uppercase()}")
                val saved = platform.mediaFiles.save(entry, call.receiveChannel())
                library.add(saved)
                call.respond(HttpStatusCode.OK, "OK")
            }
            post("/lcars/import/delete") {
                val id = call.request.queryParameters["id"].orEmpty()
                val at = call.request.queryParameters["at"]?.toLongOrNull() ?: 0L
                val name = playlists.get(id)?.name
                if (playlists.applyRemoteDelete(id, at) && name != null) onEvent("SYNC: PLAYLIST ${name.uppercase()} DELETED")
                call.respond(HttpStatusCode.OK, "OK")
            }

            // ── Remote control ──
            get("/lcars/remote/state") {
                if (!remote.allowed()) return@get call.respond(HttpStatusCode.Forbidden, "Remote control is off")
                call.respond(remote.state())
            }
            post("/lcars/remote/command") {
                if (!remote.allowed()) return@post call.respond(HttpStatusCode.Forbidden, "Remote control is off")
                val command = call.receive<RemoteCommand>()
                withContext(Dispatchers.Main) { remote.command(command) }
                call.respond(HttpStatusCode.OK, "OK")
            }
            get("/lcars/remote/library") {
                if (!remote.allowed()) return@get call.respond(HttpStatusCode.Forbidden, "Remote control is off")
                call.respond(remote.library())
            }
            post("/lcars/remote/play") {
                if (!remote.allowed()) return@post call.respond(HttpStatusCode.Forbidden, "Remote control is off")
                val request = call.receive<RemotePlay>()
                withContext(Dispatchers.Main) { remote.play(request) }
                onEvent("REMOTE: PLAYBACK STARTED BY ANOTHER DEVICE")
                call.respond(HttpStatusCode.OK, "OK")
            }
            post("/lcars/remote/playlist") {
                if (!remote.allowed()) return@post call.respond(HttpStatusCode.Forbidden, "Remote control is off")
                val request = call.receive<RemotePlayPlaylist>()
                withContext(Dispatchers.Main) { remote.playPlaylist(request) }
                onEvent("REMOTE: PLAYLIST STARTED BY ANOTHER DEVICE")
                call.respond(HttpStatusCode.OK, "OK")
            }

            post("/lcars/import/playlist") {
                val playlist = call.receive<Playlist>()
                playlists.upsert(playlist)
                onEvent("PLAYLIST RECEIVED: ${playlist.name.uppercase()} (${playlist.entries.size} ITEMS)")
                call.respond(HttpStatusCode.OK, "OK")
            }
        }
    }
}
