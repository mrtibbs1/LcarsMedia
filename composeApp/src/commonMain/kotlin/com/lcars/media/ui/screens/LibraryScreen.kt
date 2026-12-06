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
    var addTarget by remember { mutableStateOf<List<MediaItem>?>(null) }
    var showFolders by remember { mutableStateOf(false) }
    val items by c.library.items.collectAsState()
    val scanning by c.library.scanning.collectAsState()
    val error by c.library.error.collectAsState()
    val player by c.playback.state.collectAsState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MediaKind.entries.forEach { k ->
                LcarsPill(k.label, kindColor(k), selected = k == kind) { kind = k }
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
        Spacer(Modifier.height(8.dp))

        if (kind == MediaKind.PODCAST && feedsMode) {
            PodcastFeeds(c, Modifier.weight(1f), onPlayed)
        } else {
            val filtered = remember(items, kind, query) {
                items.filter { item ->
                    item.kind == kind && (query.isBlank() ||
                        listOf(item.title, item.artist, item.album, item.fileName).any { it.contains(query, ignoreCase = true) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${filtered.size} RECORDS", style = lcarsStyle(13.sp, kindColor(kind)), modifier = Modifier.weight(1f))
                LcarsPill("Play all", kindColor(kind), enabled = filtered.isNotEmpty(), height = 30.dp) {
                    c.playback.playList(filtered, 0)
                    onPlayed(filtered.first())
                }
                LcarsPill("Add all", Lcars.Gray, enabled = filtered.isNotEmpty(), height = 30.dp) { addTarget = filtered }
            }
            Spacer(Modifier.height(6.dp))
            if (filtered.isEmpty()) {
                EmptyNote(if (scanning) "Scanning library" else emptyHint(kind, c.library.canManageFolders))
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(filtered, key = { _, item -> item.id }) { i, item ->
                        MediaRow(
                            item = item,
                            active = player.current?.id == item.id,
                            onClick = {
                                c.playback.playList(filtered, i)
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
    onClick: () -> Unit,
    onAdd: (() -> Unit)?,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val color = kindColor(item.kind)
    Row(
        Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(topStart = 27.dp, bottomStart = 27.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(if (active) color.copy(alpha = 0.22f) else Lcars.Panel)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                item.title,
                style = lcarsStyle(15.sp, if (active) Lcars.Gold else Lcars.Moonlight, FontWeight.SemiBold, 0.4.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(item.artist, item.album).filter { it.isNotBlank() }.joinToString("  ·  ").ifBlank { item.fileName },
                style = lcarsStyle(12.sp, Lcars.Ice.copy(alpha = 0.8f), FontWeight.Normal, 0.4.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(formatDuration(item.durationMs), style = lcarsStyle(12.sp, Lcars.Gray), modifier = Modifier.padding(end = 8.dp))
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

@Composable
private fun PodcastFeeds(c: AppController, modifier: Modifier, onPlayed: (MediaItem) -> Unit) {
    val feeds by c.podcasts.feeds.collectAsState()
    val episodes by c.podcasts.episodes.collectAsState()
    val busy by c.podcasts.busy.collectAsState()
    val message by c.podcasts.message.collectAsState()
    val downloads by c.podcasts.downloads.collectAsState()
    val items by c.library.items.collectAsState()
    val onDevice = remember(items) {
        items.filter { it.kind == MediaKind.PODCAST }.associateBy { it.fileName.lowercase() }
    }
    var url by remember { mutableStateOf("") }
    var selectedUrl by remember { mutableStateOf<String?>(null) }
    val feed = feeds.firstOrNull { it.url == selectedUrl } ?: feeds.firstOrNull()

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val subscribe = {
                c.podcasts.subscribe(url)
                url = ""
            }
            LcarsTextField(url, { url = it }, "Podcast RSS feed URL", Modifier.weight(1f), onDone = subscribe)
            LcarsPill(if (busy) "Working" else "Subscribe", Lcars.Butterscotch, enabled = !busy && url.isNotBlank(), onClick = subscribe)
        }
        message?.let { SmallText(it.uppercase(), Lcars.Peach, Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            feeds.forEach { f ->
                LcarsPill(f.title, Lcars.Peach, selected = feed?.url == f.url, height = 30.dp) { selectedUrl = f.url }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (feed == null) {
            EmptyNote("No subscriptions. Paste a podcast RSS feed URL above.")
            return@Column
        }
        LaunchedEffect(feed.url) { if (episodes[feed.url] == null) c.podcasts.refresh(feed) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(feed.title.uppercase(), style = lcarsStyle(14.sp, Lcars.Butterscotch), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            LcarsPill("Refresh", Lcars.Bluey, height = 28.dp, enabled = !busy) { c.podcasts.refresh(feed) }
            LcarsPill("Unsubscribe", Lcars.Mars, height = 28.dp) {
                c.podcasts.unsubscribe(feed)
                selectedUrl = null
            }
        }
        Spacer(Modifier.height(6.dp))
        val list = episodes[feed.url].orEmpty()
        if (list.isEmpty()) EmptyNote(if (busy) "Retrieving episodes" else "No episodes")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(list, key = { it.audioUrl }) { ep ->
                EpisodeRow(
                    ep = ep,
                    local = onDevice[episodeFileName(ep).lowercase()],
                    progress = downloads[ep.audioUrl],
                    onPlayLocal = { item ->
                        c.playback.playList(listOf(item))
                        onPlayed(item)
                    },
                    onStream = {
                        val item = c.podcasts.streamItem(ep)
                        c.playback.playList(listOf(item))
                        onPlayed(item)
                    },
                    onDownload = { c.podcasts.download(ep) },
                )
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    ep: PodcastEpisode,
    local: MediaItem?,
    progress: Float?,
    onPlayLocal: (MediaItem) -> Unit,
    onStream: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(58.dp)
            .clip(RoundedCornerShape(topStart = 29.dp, bottomStart = 29.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(Lcars.Panel),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp).fillMaxHeight().background(if (local != null) Lcars.Gold else Lcars.Butterscotch))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(ep.title, style = lcarsStyle(14.sp, Lcars.Moonlight, FontWeight.SemiBold, 0.4.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallText("${ep.published}  ·  ${formatDuration(ep.durationMs)}${if (local != null) "  ·  ON DEVICE" else ""}")
        }
        when {
            progress != null -> Text("${(progress * 100).toInt()}%", style = lcarsStyle(14.sp, Lcars.Gold), modifier = Modifier.padding(end = 12.dp))
            local != null -> LcarsPill("Play", Lcars.Gold, height = 30.dp) { onPlayLocal(local) }
            else -> {
                LcarsPill("Stream", Lcars.Peach, height = 30.dp, onClick = onStream)
                Spacer(Modifier.width(4.dp))
                LcarsPill("Get", Lcars.Butterscotch, height = 30.dp, onClick = onDownload)
            }
        }
        Spacer(Modifier.width(8.dp))
    }
}
