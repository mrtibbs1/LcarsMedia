package com.lcars.media.sync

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
)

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

fun Playlist.summary() = PlaylistSummary(id, name, type, entries.size, entries.sumOf { it.sizeBytes }, updatedAt)
