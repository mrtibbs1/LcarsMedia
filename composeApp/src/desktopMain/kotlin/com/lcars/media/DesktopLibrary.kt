package com.lcars.media

import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.suspendCancellableCoroutine
import java.awt.KeyboardFocusManager
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlin.coroutines.resume

internal val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav", "wma", "aiff", "alac")
internal val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mkv", "webm", "avi", "mov", "wmv", "3gp", "ts", "mpg", "mpeg")
internal val MEDIA_EXTENSIONS = AUDIO_EXTENSIONS + VIDEO_EXTENSIONS

/**
 * Scans the folders you choose (defaults: Music, Videos, Podcasts, Audiobooks in your user folder).
 * Title, artist, album and length come from the tags inside each audio file; files without tags fall back
 * to their name ("Artist - Title.mp3") and folder. Kind: video extensions are video; .m4b, a folder named
 * "audiobook" or an Audiobook genre is an audiobook; a "podcast" folder or Podcast genre is a podcast;
 * the rest is music.
 */
class DesktopLibrary(private val dataDir: File, private val mediaRoot: File) : MediaLibrary {
    private val foldersFile = File(dataDir, "folders.txt")
    private val tags = TagReader(dataDir)
    private var folders: List<String> = loadFolders()

    override val canManageFolders = true
    override fun folders(): List<String> = folders

    private fun loadFolders(): List<String> {
        if (foldersFile.exists()) return foldersFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        val home = File(System.getProperty("user.home"))
        return listOf("Music", "Videos", "Podcasts", "Audiobooks")
            .map { File(home, it) }
            .filter { it.isDirectory }
            .map { it.absolutePath }
    }

    private fun saveFolders() {
        runCatching { foldersFile.writeText(folders.joinToString("\n")) }
    }

    override suspend fun pickAndAddFolder(): Boolean {
        val path = chooseFolder() ?: return false
        if (path in folders) return false
        folders = folders + path
        saveFolders()
        return true
    }

    /**
     * Shows the Windows folder picker. It is opened in its own Swing event, after the button click has
     * finished: a modal dialog opened inside Compose's click handling runs a nested event loop that breaks
     * the gesture coroutine ("Fatal exception in coroutines machinery").
     */
    private suspend fun chooseFolder(): String? = suspendCancellableCoroutine { cont ->
        SwingUtilities.invokeLater {
            val path = try {
                val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                val chooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    dialogTitle = "Add a media folder to LCARS Media"
                }
                if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.absolutePath else null
            } catch (e: Exception) {
                null
            }
            if (cont.isActive) cont.resume(path)
        }
    }

    override fun removeFolder(path: String) {
        folders = folders - path
        saveFolders()
    }

    @Volatile private var lastFolders: List<String> = emptyList()

    override fun scannedFolders(): List<String> = lastFolders

    override suspend fun scan(): List<MediaItem> = withContext(Dispatchers.IO) {
        val roots = (folders.map(::File) + mediaRoot).filter { it.isDirectory }
        val seen = HashSet<String>()
        val dirs = LinkedHashSet<String>()
        val items = roots.flatMap { root ->
            root.walkTopDown()
                .onEnter { dir ->
                    // The library folder itself is always scanned: Windows marks drive roots (D:\) hidden.
                    val visible = dir == root || (
                        !dir.isHidden && !dir.name.startsWith("$") && !dir.name.startsWith(".") &&
                            !dir.name.equals("System Volume Information", ignoreCase = true)
                        )
                    if (visible) dirs += dirPath(dir, root)
                    visible
                }
                .onFail { _, _ -> } // skip folders Windows won't let us read
                .filter { it.isFile && it.extension.lowercase() in MEDIA_EXTENSIONS }
                .filter { seen.add(it.canonicalPath) }
                .map { toItem(it, root) }
                .toList()
        }
        tags.save(items.map { it.location }.toSet())
        lastFolders = dirs.toList()
        items
    }

    private fun toItem(file: File, root: File): MediaItem {
        val ext = file.extension.lowercase()
        val path = file.absolutePath.lowercase()
        val info = if (ext in AUDIO_EXTENSIONS) tags.read(file) else null
        val genre = info?.genre.orEmpty().lowercase()
        val kind = when {
            ext in VIDEO_EXTENSIONS -> MediaKind.VIDEO
            ext == "m4b" || "audiobook" in path || "audiobook" in genre || "audio book" in genre -> MediaKind.AUDIOBOOK
            "podcast" in path || "podcast" in genre -> MediaKind.PODCAST
            else -> MediaKind.MUSIC
        }
        val base = file.nameWithoutExtension
        val (nameArtist, nameTitle) = if (" - " in base) {
            base.substringBefore(" - ").trim() to base.substringAfter(" - ").trim()
        } else {
            "" to base
        }
        val parent = file.parentFile?.name.orEmpty()
        val folderAlbum = if (parent.equals(kind.name, ignoreCase = true)) "" else parent
        return MediaItem(
            id = "file:${file.absolutePath}",
            title = info?.title?.takeIf { it.isNotBlank() } ?: nameTitle,
            artist = info?.artist?.takeIf { it.isNotBlank() } ?: nameArtist,
            album = info?.album?.takeIf { it.isNotBlank() } ?: folderAlbum,
            kind = kind,
            durationMs = info?.durationMs ?: 0L,
            sizeBytes = file.length(),
            fileName = file.name,
            location = file.absolutePath,
            folder = folderPath(file, root),
        )
    }

    /** "<library folder name>/<subfolders…>" for the Folders view. */
    private fun folderPath(file: File, root: File): String = dirPath(file.parentFile ?: root, root)

    private fun dirPath(dir: File, root: File): String {
        val relative = runCatching { dir.relativeTo(root).invariantSeparatorsPath }.getOrDefault("")
        val name = rootLabel(root)
        return if (relative.isBlank() || relative == ".") name else "$name/$relative"
    }

    /** A library folder's name; a whole drive (D:\) has none, so it shows as "D:". */
    private fun rootLabel(root: File): String =
        root.name.ifBlank { root.path.trimEnd('\\', '/').ifBlank { root.path } }
}
