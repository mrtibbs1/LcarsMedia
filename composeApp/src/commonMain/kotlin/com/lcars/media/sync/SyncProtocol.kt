package com.lcars.media.sync

import com.lcars.media.model.MediaKind
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PlaylistType
import kotlinx.serialization.Serializable

/*
 * LCARS sync protocol v1 — plain HTTP + JSON, identical over Wi-Fi and over USB.
 * Every app runs a small server on SYNC_PORT. The device that starts a transfer is the
 * client and can both pull (receive) and push (send), so a single connection direction is
 * enough. Over USB the Windows app uses `adb forward` to reach the phone's server.
 *
 *   GET  /lcars/info                     -> DeviceInfo
 *   GET  /lcars/playlists                -> [PlaylistSummary]
 *   GET  /lcars/playlists/{id}           -> Playlist
 *   GET  /lcars/media?key=<name|size>    -> raw file bytes
 *   POST /lcars/import/missing  EntryList -> KeyList (entries the receiver does not have)
 *   POST /lcars/import/media?entry=<json> raw bytes -> stores the file
 *   POST /lcars/import/playlist Playlist  -> stores / replaces the playlist
 *   POST /lcars/import/delete?id=&at=     -> deletes a synced playlist if not changed since `at`
 *
 * Remote control (refused with 403 when the target has it switched off):
 *   GET  /lcars/remote/state               -> RemoteState
 *   POST /lcars/remote/command RemoteCommand
 *   GET  /lcars/remote/library             -> [RemoteItem]
 *   POST /lcars/remote/play RemotePlay     -> plays those items on the target
 *   POST /lcars/remote/playlist RemotePlayPlaylist
 */

const val SYNC_PORT = 47810
const val USB_LOCAL_PORT = 47811
const val SERVICE_TYPE = "_lcars._tcp"
const val PROTOCOL_VERSION = 1

@Serializable
data class DeviceInfo(
    val name: String,
    val platform: String,
    val appVersion: String,
    val protocol: Int = PROTOCOL_VERSION,
)

@Serializable
data class PlaylistSummary(
    val id: String,
    val name: String,
    val type: PlaylistType,
    val count: Int,
    val totalBytes: Long,
    val updatedAt: Long,
    val sync: Boolean = false,
    /** A deleted synced playlist ("tombstone"), so the deletion reaches the other devices. */
    val deleted: Boolean = false,
)

@Serializable
data class RemoteState(
    val title: String = "",
    val artist: String = "",
    val kind: MediaKind? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Int = 100,
    val shuffle: Boolean = false,
    val repeat: Boolean = false,
    val index: Int = 0,
    val queueSize: Int = 0,
)

/** action: toggle, next, prev, seek (value = ms), skip (value = ±ms), volume (0–100), shuffle, repeat */
@Serializable
data class RemoteCommand(val action: String, val value: Long = 0)

@Serializable
data class RemoteItem(val id: String, val title: String, val artist: String, val kind: MediaKind, val durationMs: Long)

@Serializable
data class RemotePlay(val ids: List<String>, val index: Int = 0)

@Serializable
data class RemotePlayPlaylist(val id: String, val shuffle: Boolean = false)

/** What the sync server needs from the app to be remote-controlled. */
interface RemoteHandler {
    fun allowed(): Boolean
    fun state(): RemoteState
    fun command(cmd: RemoteCommand)
    fun library(): List<RemoteItem>
    fun play(request: RemotePlay)
    fun playPlaylist(request: RemotePlayPlaylist)
}

@Serializable
data class EntryList(val entries: List<PlaylistEntry>)

@Serializable
data class KeyList(val keys: List<String>)

enum class Via(val label: String) { WIFI("WI-FI"), USB("USB"), MANUAL("DIRECT IP") }

data class RemoteDevice(val name: String, val host: String, val port: Int, val via: Via) {
    val id: String get() = "$host:$port"

    fun url(path: String): String {
        val h = if (host.contains(':')) "[$host]" else host
        return "http://$h:$port$path"
    }
}

fun Playlist.summary() = PlaylistSummary(id, name, type, entries.size, entries.sumOf { it.sizeBytes }, updatedAt, sync)
