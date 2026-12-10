package com.lcars.media.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.data.episodeFileName
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.model.PlaylistType
import com.lcars.media.model.PodcastEpisode
import com.lcars.media.ui.components.EmptyNote
import com.lcars.media.ui.components.LcarsDialog
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsTextField
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.components.enterSlide
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.kindColor
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatDuration
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(c: AppController, compact: Boolean, onPlayed: (MediaItem) -> Unit) {
    var kind by remember { mutableStateOf(MediaKind.MUSIC) }
    var query by remember { mutableStateOf("") }
    var feedsMode by remember { mutableStateOf(false) }
    // Folders view, remembered per tab (Music, Audiobooks, Video).
    var folderView by remember { mutableStateOf(emptySet<MediaKind>()) }
    var folderPath by remember { mutableStateOf(emptyList<String>()) }
    var addTarget by remember { mutableStateOf<List<MediaItem>?>(null) }
    var showFolders by remember { mutableStateOf(false) }
    val items by c.library.items.collectAsState()
    val knownFolders by c.library.allFolders.collectAsState()
    val scanning by c.library.scanning.collectAsState()
    val error by c.library.error.collectAsState()
    val player by c.playback.state.collectAsState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MediaKind.entries.forEach { k ->
                LcarsPill(k.label, kindColor(k), selected = k == kind) {
                    kind = k
                    folderPath = emptyList()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LcarsTextField(query, { query = it }, "Search records", Modifier.weight(1f))
            LcarsPill(if (scanning) "Scanning" else "Rescan", Lcars.Bluey, enabled = !scanning) { c.library.refresh() }
            if (c.library.canManageFolders) LcarsPill("Folders", Lcars.Violet) { showFolders = true }
        }
        error?.let { SmallText("SCAN ERROR: $it", Lcars.Mars) }
        if (kind == MediaKind.PODCAST) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LcarsPill("On device", Lcars.Butterscotch, selected = !feedsMode, height = 30.dp) { feedsMode = false }
                LcarsPill("Feeds", Lcars.Butterscotch, selected = feedsMode, height = 30.dp) { feedsMode = true }
            }
        }
        if (kind in FOLDER_KINDS) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val on = kind in folderView
                val allLabel = if (kind == MediaKind.AUDIOBOOK) "All audiobooks" else "All ${noun(kind, 2)}"
                LcarsPill(allLabel, kindColor(kind), selected = !on, height = 30.dp) { folderView = folderView - kind }
                LcarsPill("Folders", kindColor(kind), selected = on, height = 30.dp) {
                    folderView = folderView + kind
                    folderPath = emptyList()
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        if (kind == MediaKind.PODCAST && feedsMode) {
            PodcastFeedsView(c, Modifier.weight(1f), onPlayed)
        } else {
            val filtered = remember(items, kind, query) {
                items.filter { item ->
                    item.kind == kind && (query.isBlank() ||
                        listOf(item.title, item.artist, item.album, item.fileName).any { it.contains(query, ignoreCase = true) })
                }
            }
            val folderMode = kind in FOLDER_KINDS && kind in folderView
            // Folders view: the videos under the open folder (all levels), its subfolders and the videos directly in it.
            val inFolder = remember(filtered, folderMode, folderPath) {
                if (folderMode) filtered.filter { folderSegments(it).take(folderPath.size) == folderPath } else filtered
            }
            // Subfolders of the open folder: those holding matching items, plus every other folder on disk
            // (shown with a count of 0) unless a search is narrowing the list.
            val subfolders = remember(inFolder, folderMode, folderPath, knownFolders, query) {
                if (!folderMode) emptyList()
                else {
                    val counts = inFolder.filter { folderSegments(it).size > folderPath.size }
                        .groupingBy { folderSegments(it)[folderPath.size] }
                        .eachCount()
                    val others = if (query.isNotBlank()) emptyList() else knownFolders
                        .map(::pathSegments)
                        .filter { it.size > folderPath.size && it.take(folderPath.size) == folderPath }
                        .map { it[folderPath.size] }
                    (counts.keys + others).distinct()
                        .sortedBy { it.lowercase() }
                        .map { it to (counts[it] ?: 0) }
                }
            }
            val shown = remember(inFolder, folderMode, folderPath) {
                if (folderMode) inFolder.filter { folderSegments(it).size == folderPath.size } else inFolder
            }

            if (folderMode) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcarsPill("All folders", Lcars.Butterscotch, selected = folderPath.isEmpty(), height = 30.dp, roundRight = folderPath.isEmpty()) {
                        folderPath = emptyList()
                    }
                    folderPath.forEachIndexed { i, segment ->
                        val last = i == folderPath.lastIndex
                        LcarsPill(segment, Lcars.Gold, selected = last, height = 30.dp, roundLeft = false, roundRight = last) {
                            folderPath = folderPath.take(i + 1)
                        }
                    }
                    if (folderPath.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        LcarsPill("Up", Lcars.Bluey, height = 30.dp) { folderPath = folderPath.dropLast(1) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (folderMode) "${subfolders.size} FOLDERS  ·  ${inFolder.size} ${noun(kind, inFolder.size).uppercase()}" else "${filtered.size} RECORDS",
                    style = lcarsStyle(13.sp, kindColor(kind)),
                    modifier = Modifier.weight(1f),
                )
                LcarsPill("Play all", kindColor(kind), enabled = inFolder.isNotEmpty(), height = 30.dp) {
                    c.playback.playList(inFolder, 0)
                    onPlayed(inFolder.first())
                }
                LcarsPill("Add all", Lcars.Gray, enabled = inFolder.isNotEmpty(), height = 30.dp) { addTarget = inFolder }
            }
            Spacer(Modifier.height(6.dp))
            if (inFolder.isEmpty() && subfolders.isEmpty()) {
                EmptyNote(
                    when {
                        scanning -> "Scanning library"
                        folderMode && folderPath.isNotEmpty() -> "No ${noun(kind, 2)} in this folder"
                        else -> emptyHint(kind, c.library.canManageFolders)
                    },
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(subfolders, key = { _, f -> "folder:${folderPath.joinToString("/")}/${f.first}" }) { i, (name, count) ->
                        FolderRow(
                            name,
                            if (count == 0) "no ${noun(kind, 2)}" else "$count ${noun(kind, count)}",
                            if (count == 0) Lcars.Gray else kindColor(kind),
                            Modifier.enterSlide(i),
                        ) { folderPath = folderPath + name }
                    }
                    itemsIndexed(shown, key = { _, item -> item.id }) { i, item ->
                        MediaRow(
                            item = item,
                            modifier = Modifier.enterSlide(subfolders.size + i),
                            active = player.current?.id == item.id,
                            onClick = {
                                c.playback.playList(shown, i)
                                onPlayed(item)
                            },
                            onAdd = { addTarget = listOf(item) },
                        )
                    }
                }
            }
        }
    }

    addTarget?.let { AddToPlaylistDialog(c, it) { addTarget = null } }
    if (showFolders) FoldersDialog(c) { showFolders = false }
}

private fun emptyHint(kind: MediaKind, desktop: Boolean): String = when {
    desktop -> "No ${kind.label} found. Press FOLDERS to add the folders that hold your ${kind.label.lowercase()}."
    kind == MediaKind.PODCAST -> "No podcasts on device. Open FEEDS to subscribe and download episodes."
    else -> "No ${kind.label} found on this device. Allow media access, or receive files from your PC in TRANSFER."
}

@Composable
fun MediaRow(
    item: MediaItem,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onAdd: (() -> Unit)?,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val color = kindColor(item.kind)
    Row(
        modifier
            .fillMaxWidth()
            .height(70.dp)
            .clip(RoundedCornerShape(topStart = 35.dp, bottomStart = 35.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(if (active) color.copy(alpha = 0.22f) else Lcars.Panel)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Title large, artist on its own line underneath.
            Text(
                item.title,
                style = lcarsStyle(22.sp, if (active) Lcars.Gold else Lcars.Moonlight, FontWeight.SemiBold, 0.6.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                displayArtist(item.artist, item.album).uppercase(),
                style = lcarsStyle(15.sp, color, FontWeight.Medium, 1.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(formatDuration(item.durationMs), style = lcarsStyle(14.sp, Lcars.Gray), modifier = Modifier.padding(end = 10.dp))
        trailing()
        if (onAdd != null) {
            LcarsPill("+", Lcars.Gray, height = 30.dp, onClick = onAdd)
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
fun AddToPlaylistDialog(c: AppController, items: List<MediaItem>, onDismiss: () -> Unit) {
    val playlists by c.playlists.playlists.collectAsState()
    val type = if (items.all { it.kind == MediaKind.VIDEO }) PlaylistType.VIDEO else PlaylistType.AUDIO
    var name by remember { mutableStateOf("") }
    val matching = playlists.filter { it.type == type }
    LcarsDialog("Add ${items.size} to ${type.name.lowercase()} playlist", Lcars.Butterscotch, onDismiss) {
        if (matching.isEmpty()) SmallText("NO ${type.name} PLAYLISTS ON FILE — CREATE ONE BELOW")
        Column(
            Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            matching.forEach { p ->
                LcarsPill("${p.name}  (${p.entries.size})", if (type == PlaylistType.VIDEO) Lcars.Gold else Lcars.Ice, Modifier.fillMaxWidth()) {
                    c.playlists.addItems(p.id, items)
                    onDismiss()
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LcarsTextField(name, { name = it }, "New ${type.name.lowercase()} playlist", Modifier.weight(1f))
            LcarsPill("Create", Lcars.Tangerine, enabled = name.isNotBlank()) {
                c.playlists.create(name, type, items)
                onDismiss()
            }
        }
        Spacer(Modifier.height(8.dp))
        LcarsPill("Cancel", Lcars.Gray, onClick = onDismiss)
    }
}

@Composable
private fun FoldersDialog(c: AppController, onDismiss: () -> Unit) {
    var folders by remember { mutableStateOf(c.library.folders()) }
    val scope = rememberCoroutineScope()
    LcarsDialog("Library folders", Lcars.Violet, onDismiss) {
        SmallText("LCARS MEDIA SCANS THESE FOLDERS (AND SUBFOLDERS). FILES RECEIVED FROM YOUR PHONE ARE ALWAYS INCLUDED.")
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            folders.forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f, style = lcarsStyle(13.sp, Lcars.Moonlight, FontWeight.Medium, 0.3.sp), maxLines = 2, modifier = Modifier.weight(1f))
                    LcarsPill("Remove", Lcars.Mars, height = 28.dp) {
                        c.library.removeFolder(f)
                        folders = c.library.folders()
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LcarsPill("Add folder", Lcars.Violet) {
                scope.launch {
                    c.library.addFolder()
                    folders = c.library.folders()
                }
            }
            LcarsPill("Done", Lcars.Gray, onClick = onDismiss)
        }
    }
}

/** Artist line under a title: the artist, else the album (audiobooks, video folders), else "Unknown artist". */
fun displayArtist(artist: String, album: String = ""): String =
    artist.ifBlank { album }.ifBlank { "Unknown artist" }

/** An item's source folder as path segments; items with no folder go under "Other". */
private fun folderSegments(item: MediaItem): List<String> = pathSegments(item.folder).ifEmpty { listOf("Other") }

private fun pathSegments(path: String): List<String> = path.split('/').map { it.trim() }.filter { it.isNotEmpty() }

/** Tabs that offer a Folders view. Podcasts are organised by feed instead. */
private val FOLDER_KINDS = setOf(MediaKind.MUSIC, MediaKind.AUDIOBOOK, MediaKind.VIDEO)

private fun noun(kind: MediaKind, count: Int): String {
    val one = when (kind) {
        MediaKind.MUSIC -> "song"
        MediaKind.VIDEO -> "video"
        MediaKind.AUDIOBOOK -> "file"
        MediaKind.PODCAST -> "episode"
    }
    return if (count == 1) one else one + "s"
}

@Composable
private fun FolderRow(name: String, countText: String, color: Color, modifier: Modifier, onOpen: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .height(70.dp)
            .clip(RoundedCornerShape(topStart = 35.dp, bottomStart = 35.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(Lcars.Panel)
            .clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp).fillMaxHeight().background(Lcars.Butterscotch))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = lcarsStyle(22.sp, Lcars.Moonlight, FontWeight.SemiBold, 0.6.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "FOLDER  ·  ${countText.uppercase()}",
                style = lcarsStyle(15.sp, color, FontWeight.Medium, 1.sp),
                maxLines = 1,
            )
        }
        LcarsPill("Open", Lcars.Butterscotch, height = 30.dp, onClick = onOpen)
        Spacer(Modifier.width(10.dp))
    }
}
