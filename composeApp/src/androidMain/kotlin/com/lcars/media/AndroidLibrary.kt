package com.lcars.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Reads the phone's MediaStore (music, podcasts, audiobooks, video) plus files received by LCARS Media. */
class AndroidLibrary(private val context: Context, private val mediaRoot: File) : MediaLibrary {

    override suspend fun scan(): List<MediaItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<MediaItem>()
        if (canRead(audio = true)) out += scanAudio()
        if (canRead(audio = false)) out += scanVideo()
        out += scanAppFiles()
        out.distinctBy { it.id }
    }

    private fun canRead(audio: Boolean): Boolean {
        val perm = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                if (audio) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_MEDIA_VIDEO
            else -> Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun scanAudio(): List<MediaItem> {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val hasBookColumn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val cols = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.IS_MUSIC,
            MediaStore.Audio.Media.IS_PODCAST,
        )
        if (hasBookColumn) cols += MediaStore.Audio.Media.IS_AUDIOBOOK
        @Suppress("DEPRECATION")
        val pathColumn = if (hasBookColumn) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        cols += pathColumn
        val result = mutableListOf<MediaItem>()
        context.contentResolver.query(uri, cols.toTypedArray(), null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val iMime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val iMusic = c.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_MUSIC)
            val iPodcast = c.getColumnIndexOrThrow(MediaStore.Audio.Media.IS_PODCAST)
            val iBook = if (hasBookColumn) c.getColumnIndex(MediaStore.Audio.Media.IS_AUDIOBOOK) else -1
            val iPath = c.getColumnIndex(pathColumn)
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                val isMusic = c.getInt(iMusic) != 0
                val isPodcast = c.getInt(iPodcast) != 0
                val isBook = (iBook >= 0 && c.getInt(iBook) != 0) || name.endsWith(".m4b", ignoreCase = true)
                if (!isMusic && !isPodcast && !isBook) continue // ringtones, notifications, recordings
                val id = c.getLong(iId)
                result += MediaItem(
                    id = "ms:a:$id",
                    title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                    artist = c.getString(iArtist)?.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: "",
                    album = c.getString(iAlbum)?.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: "",
                    kind = when {
                        isBook -> MediaKind.AUDIOBOOK
                        isPodcast -> MediaKind.PODCAST
                        else -> MediaKind.MUSIC
                    },
                    durationMs = c.getLong(iDur),
                    sizeBytes = c.getLong(iSize),
                    fileName = name,
                    location = ContentUris.withAppendedId(uri, id).toString(),
                    mimeType = c.getString(iMime) ?: "",
                    folder = androidFolder(if (iPath >= 0) c.getString(iPath).orEmpty() else "", hasBookColumn),
                )
            }
        }
        return result
    }

    /** RELATIVE_PATH ("Music/Album/") on Android 10+, else the full file path: both become "Music/Album". */
    private fun androidFolder(raw: String, isRelative: Boolean): String =
        if (isRelative) raw.trim('/') else raw.substringBeforeLast('/', "").substringAfter("/storage/emulated/0/", "").trim('/')

    private fun scanVideo(): List<MediaItem> {
        val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val hasRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        @Suppress("DEPRECATION")
        val pathColumn = if (hasRelativePath) MediaStore.Video.Media.RELATIVE_PATH else MediaStore.Video.Media.DATA
        val cols = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            pathColumn,
        )
        val result = mutableListOf<MediaItem>()
        context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(cols[0])
            val iTitle = c.getColumnIndexOrThrow(cols[1])
            val iDur = c.getColumnIndexOrThrow(cols[2])
            val iSize = c.getColumnIndexOrThrow(cols[3])
            val iName = c.getColumnIndexOrThrow(cols[4])
            val iMime = c.getColumnIndexOrThrow(cols[5])
            val iBucket = c.getColumnIndexOrThrow(cols[6])
            val iPath = c.getColumnIndex(pathColumn)
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                val id = c.getLong(iId)
                val rawPath = if (iPath >= 0) c.getString(iPath).orEmpty() else ""
                // RELATIVE_PATH is "Movies/Trips/"; older Androids give the full file path instead.
                val folder = if (hasRelativePath) {
                    rawPath.trim('/')
                } else {
                    rawPath.substringBeforeLast('/', "").substringAfter("/storage/emulated/0/", "").trim('/')
                }.ifBlank { c.getString(iBucket).orEmpty() }
                result += MediaItem(
                    id = "ms:v:$id",
                    title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                    album = c.getString(iBucket) ?: "",
                    kind = MediaKind.VIDEO,
                    durationMs = c.getLong(iDur),
                    sizeBytes = c.getLong(iSize),
                    fileName = name,
                    location = ContentUris.withAppendedId(uri, id).toString(),
                    mimeType = c.getString(iMime) ?: "",
                    folder = folder,
                )
            }
        }
        return result
    }

    /** Files received over Wi-Fi/USB and downloaded podcast episodes. */
    private fun scanAppFiles(): List<MediaItem> {
        if (!mediaRoot.exists()) return emptyList()
        return mediaRoot.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".part") && it.extension.lowercase() in MEDIA_EXTENSIONS }
            .map { file -> fileItem(file) }
            .toList()
    }

    private fun fileItem(file: File): MediaItem {
        val kind = MediaKind.entries.firstOrNull { it.name == file.parentFile?.name }
            ?: if (file.extension.lowercase() in VIDEO_EXTENSIONS) MediaKind.VIDEO else MediaKind.MUSIC
        var title = file.nameWithoutExtension
        var artist = ""
        var album = ""
        var duration = 0L
        runCatching {
            MediaMetadataRetriever().apply {
                setDataSource(context, Uri.fromFile(file))
                extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
                artist = extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
                album = extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
                duration = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                release()
            }
        }
        if (artist.isBlank() && title.contains(" - ")) {
            artist = title.substringBefore(" - ").trim()
            title = title.substringAfter(" - ").trim()
        }
        return MediaItem(
            id = "file:${file.absolutePath}",
            title = title,
            artist = artist,
            album = album,
            kind = kind,
            durationMs = duration,
            sizeBytes = file.length(),
            fileName = file.name,
            location = file.absolutePath,
            folder = "LCARS Media/" + (file.parentFile?.name ?: ""),
        )
    }
}

internal val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "aiff", "alac")
internal val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mkv", "webm", "avi", "mov", "wmv", "3gp", "ts")
internal val MEDIA_EXTENSIONS = AUDIO_EXTENSIONS + VIDEO_EXTENSIONS
