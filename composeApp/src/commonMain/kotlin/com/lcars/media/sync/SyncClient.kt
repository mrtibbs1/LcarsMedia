package com.lcars.media.sync

import com.lcars.media.MediaFiles
import com.lcars.media.model.LcarsJson
import com.lcars.media.model.MediaItem
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel

class SyncClient {
    private val http = HttpClient(CIO) {
        engine { requestTimeout = 0 } // large media files: no overall time limit
        install(HttpTimeout) { connectTimeoutMillis = 5_000 }
        install(ContentNegotiation) { json(LcarsJson) }
        expectSuccess = true
    }

    suspend fun info(d: RemoteDevice): DeviceInfo = http.get(d.url("/lcars/info")).body()

    suspend fun playlists(d: RemoteDevice): List<PlaylistSummary> = http.get(d.url("/lcars/playlists")).body()

    suspend fun playlist(d: RemoteDevice, id: String): Playlist = http.get(d.url("/lcars/playlists/$id")).body()

    suspend fun missing(d: RemoteDevice, entries: List<PlaylistEntry>): List<String> =
        http.post(d.url("/lcars/import/missing")) {
            contentType(ContentType.Application.Json)
            setBody(EntryList(entries))
        }.body<KeyList>().keys

    suspend fun download(d: RemoteDevice, entry: PlaylistEntry, consume: suspend (ByteReadChannel) -> Unit) {
        http.prepareGet(d.url("/lcars/media")) { parameter("key", entry.key) }
            .execute { response -> consume(response.bodyAsChannel()) }
    }

    suspend fun upload(
        d: RemoteDevice,
        entry: PlaylistEntry,
        item: MediaItem,
        files: MediaFiles,
        onProgress: (Long) -> Unit,
    ) {
        http.post(d.url("/lcars/import/media")) {
            parameter("entry", LcarsJson.encodeToString(PlaylistEntry.serializer(), entry))
            setBody(object : OutgoingContent.WriteChannelContent() {
                override val contentType: ContentType = ContentType.Application.OctetStream
                override suspend fun writeTo(channel: ByteWriteChannel) {
                    files.copyTo(item, channel, onProgress)
                }
            })
        }
    }

    suspend fun deletePlaylist(d: RemoteDevice, id: String, at: Long) {
        http.post(d.url("/lcars/import/delete")) {
            parameter("id", id)
            parameter("at", at)
        }
    }

    // ── Remote control ──
    suspend fun remoteState(d: RemoteDevice): RemoteState = http.get(d.url("/lcars/remote/state")).body()

    suspend fun remoteCommand(d: RemoteDevice, command: RemoteCommand) {
        http.post(d.url("/lcars/remote/command")) {
            contentType(ContentType.Application.Json)
            setBody(command)
        }
    }

    suspend fun remoteLibrary(d: RemoteDevice): List<RemoteItem> = http.get(d.url("/lcars/remote/library")).body()

    suspend fun remotePlay(d: RemoteDevice, request: RemotePlay) {
        http.post(d.url("/lcars/remote/play")) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
    }

    suspend fun remotePlayPlaylist(d: RemoteDevice, request: RemotePlayPlaylist) {
        http.post(d.url("/lcars/remote/playlist")) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
    }

    suspend fun sendPlaylist(d: RemoteDevice, playlist: Playlist) {
        http.post(d.url("/lcars/import/playlist")) {
            contentType(ContentType.Application.Json)
            setBody(playlist)
        }
    }
}
