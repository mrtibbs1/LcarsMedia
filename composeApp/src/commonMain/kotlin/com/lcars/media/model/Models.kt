package com.lcars.media.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Shared JSON settings for files on disk and for the sync protocol. */
val LcarsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
}

@Serializable
enum class MediaKind(val label: String) {
    MUSIC("Music"),
    PODCAST("Podcasts"),
    AUDIOBOOK("Audiobooks"),
    VIDEO("Video");

    /** Spoken-word media remembers where you stopped and offers skip / speed controls. */
    val isSpoken: Boolean get() = this == PODCAST || this == AUDIOBOOK
}

/** Identity of a media file that is the same on every device: file name + size. */
fun mediaKey(fileName: String, sizeBytes: Long): String = "${fileName.lowercase()}|$sizeBytes"

/** A playable file on THIS device. [location] is a file path, content:// URI or http(s) URL. */
@Serializable
data class MediaItem(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val kind: MediaKind,
    val durationMs: Long = 0,
    val sizeBytes: Long = 0,
    val fileName: String,
    val location: String,
    val mimeType: String = "",
    /** Source folder path for the Folders view, e.g. "Videos/Trips/2024" ('/'-separated, no file name). */
    val folder: String = "",
) {
    val key: String get() = mediaKey(fileName, sizeBytes)
}

/**
 * A playlist entry is portable: it does not store a local path, so a playlist made on
 * Windows resolves on Android (and vice versa) once the same file exists there.
 */
@Serializable
data class PlaylistEntry(
    val fileName: String,
    val sizeBytes: Long,
    val title: String,
    val artist: String = "",
    val kind: MediaKind,
    val durationMs: Long = 0,
) {
    val key: String get() = mediaKey(fileName, sizeBytes)
}

fun MediaItem.toEntry() = PlaylistEntry(fileName, sizeBytes, title, artist, kind, durationMs)

@Serializable
enum class PlaylistType { AUDIO, VIDEO }

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val type: PlaylistType = PlaylistType.AUDIO,
    val entries: List<PlaylistEntry> = emptyList(),
    val updatedAt: Long = 0,
    /** Auto-sync: kept identical on every LCARS device on the network. */
    val sync: Boolean = false,
)

/** Per-device switches. */
@Serializable
data class DeviceSettings(
    val allowRemoteControl: Boolean = true,
    val autoSync: Boolean = true,
    /** LCARS colour scheme id (see LcarsPalettes). */
    val theme: String = "PICARD",
)

/**
 * A podcast subscription and its storage rules.
 * [keepLatest] newest episodes are downloaded automatically when [autoDownload] is on.
 * Downloaded episodes are deleted after [retentionDays] days (0 = keep forever), and right after
 * being played when [deleteWhenPlayed] is on. Episodes marked "Keep" are never deleted automatically.
 */
@Serializable
data class PodcastFeed(
    val url: String,
    val title: String,
    val autoDownload: Boolean = true,
    val keepLatest: Int = 3,
    val retentionDays: Int = 7,
    val deleteWhenPlayed: Boolean = false,
)

/** One downloaded episode, remembered so it is not downloaded twice and so it can expire. */
@Serializable
data class DownloadRecord(
    val feedUrl: String,
    val audioUrl: String,
    val fileName: String,
    val title: String,
    val downloadedAt: Long,
    val played: Boolean = false,
    val keep: Boolean = false,
    val removed: Boolean = false,
)

/** How often to look for new episodes. */
@Serializable
data class PodcastSettings(
    val checkEveryHours: Int = 6,
    val wifiOnly: Boolean = true,
    val lastCheck: Long = 0,
)

data class PodcastEpisode(
    val feedUrl: String,
    val feedTitle: String,
    val title: String,
    val audioUrl: String,
    val published: String,
    val durationMs: Long,
    val sizeBytes: Long,
)
