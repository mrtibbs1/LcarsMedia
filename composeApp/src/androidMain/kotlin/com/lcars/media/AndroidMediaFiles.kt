package com.lcars.media

import android.content.Context
import com.lcars.media.model.MediaItem
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.util.sanitizeFileName
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

class AndroidMediaFiles(private val context: Context, private val mediaRoot: File) : MediaFiles {

    private fun open(item: MediaItem): InputStream =
        if (item.location.startsWith("content://")) {
            context.contentResolver.openInputStream(uriOf(item.location))
                ?: error("Cannot open ${item.fileName}")
        } else {
            FileInputStream(File(item.location))
        }

    override suspend fun copyTo(item: MediaItem, out: ByteWriteChannel, onProgress: (Long) -> Unit) {
        withContext(Dispatchers.IO) {
            open(item).use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.writeFully(buffer, 0, n)
                    total += n
                    onProgress(total)
                }
            }
            out.flush()
        }
    }

    override suspend fun delete(item: MediaItem): Boolean = withContext(Dispatchers.IO) {
        if (item.location.startsWith("content://") || item.location.startsWith("http")) return@withContext false
        val file = File(item.location)
        // Safety: only files inside LCARS Media's own folder are ever deleted.
        if (!file.canonicalPath.startsWith(mediaRoot.canonicalPath)) return@withContext false
        file.exists() && file.delete()
    }

    override suspend fun save(entry: PlaylistEntry, input: ByteReadChannel, onProgress: (Long) -> Unit): MediaItem =
        withContext(Dispatchers.IO) {
            val dir = File(mediaRoot, entry.kind.name).apply { mkdirs() }
            val target = uniqueFile(dir, sanitizeFileName(entry.fileName))
            val part = File(dir, target.name + ".part")
            try {
                FileOutputStream(part).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.readAvailable(buffer, 0, buffer.size)
                        if (n == -1) break
                        if (n > 0) {
                            out.write(buffer, 0, n)
                            total += n
                            onProgress(total)
                        }
                    }
                }
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
            } catch (e: Exception) {
                part.delete()
                throw e
            }
            MediaItem(
                id = "file:${target.absolutePath}",
                title = entry.title,
                artist = entry.artist,
                kind = entry.kind,
                durationMs = entry.durationMs,
                sizeBytes = target.length(),
                fileName = target.name,
                location = target.absolutePath,
                folder = "LCARS Media/${entry.kind.name}",
            )
        }
}

/** Never overwrites a different file: "song.mp3" → "song (1).mp3". Same name and size is reused. */
internal fun uniqueFile(dir: File, name: String): File {
    var candidate = File(dir, name)
    var n = 1
    val base = name.substringBeforeLast('.')
    val ext = name.substringAfterLast('.', "")
    while (candidate.exists()) {
        candidate = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
        n++
    }
    return candidate
}
