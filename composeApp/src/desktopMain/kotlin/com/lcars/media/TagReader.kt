package com.lcars.media

import com.lcars.media.model.LcarsJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level
import java.util.logging.Logger

/** The song information stored inside an audio file (ID3, MP4, Vorbis, FLAC, WMA tags). */
@Serializable
data class AudioTags(
    val modified: Long,
    val size: Long,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val durationMs: Long = 0,
)

/**
 * Reads tags with jaudiotagger, remembering results in `tag_cache.json` so a rescan only reads files
 * that are new or changed since the last scan.
 */
class TagReader(dataDir: File) {
    private val cacheFile = File(dataDir, "tag_cache.json")
    private val serializer = MapSerializer(String.serializer(), AudioTags.serializer())
    private var cache: ConcurrentHashMap<String, AudioTags>? = null
    private var dirty = false

    init {
        // jaudiotagger logs every unusual frame it meets; keep the console quiet.
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    private fun cache(): ConcurrentHashMap<String, AudioTags> = cache ?: ConcurrentHashMap<String, AudioTags>().also { map ->
        runCatching {
            if (cacheFile.exists()) map.putAll(LcarsJson.decodeFromString(serializer, cacheFile.readText()))
        }
        cache = map
    }

    /** Tags for [file], from the cache when the file is unchanged; null when the file has no readable tags. */
    fun read(file: File): AudioTags? {
        val key = file.absolutePath
        val modified = file.lastModified()
        val size = file.length()
        val cached = cache()[key]
        if (cached != null && cached.modified == modified && cached.size == size) return cached.takeIf { it.hasInfo() }
        val fresh = readFromFile(file, modified, size)
        cache()[key] = fresh
        dirty = true
        return fresh.takeIf { it.hasInfo() }
    }

    /** Drops entries for files that no longer exist, then writes the cache if anything changed. */
    fun save(seenPaths: Set<String>) {
        val map = cache()
        if (map.keys.retainAll(seenPaths)) dirty = true
        if (!dirty) return
        runCatching {
            val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            tmp.writeText(LcarsJson.encodeToString(serializer, HashMap(map)))
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(tmp.readText())
                tmp.delete()
            }
            dirty = false
        }
    }

    private fun AudioTags.hasInfo() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank() || durationMs > 0

    private fun readFromFile(file: File, modified: Long, size: Long): AudioTags = try {
        val audio = AudioFileIO.read(file)
        val tag = audio.tag
        fun field(key: FieldKey): String = runCatching { tag?.getFirst(key).orEmpty().trim() }.getOrDefault("")
        AudioTags(
            modified = modified,
            size = size,
            title = field(FieldKey.TITLE),
            artist = field(FieldKey.ARTIST).ifBlank { field(FieldKey.ALBUM_ARTIST) },
            album = field(FieldKey.ALBUM),
            genre = field(FieldKey.GENRE),
            durationMs = (audio.audioHeader?.trackLength ?: 0).toLong() * 1000L,
        )
    } catch (t: Throwable) {
        // Unsupported format or damaged tags: fall back to the file name (an empty entry is cached too).
        AudioTags(modified = modified, size = size)
    }
}
