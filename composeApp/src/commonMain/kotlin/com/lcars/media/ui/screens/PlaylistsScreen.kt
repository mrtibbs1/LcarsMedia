package com.lcars.media.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.model.MediaItem
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PlaylistType
import com.lcars.media.ui.components.EmptyNote
import com.lcars.media.ui.components.LcarsDialog
import com.lcars.media.ui.components.LcarsPanel
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsTextField
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.components.enterSlide
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.kindColor
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatBytes
import com.lcars.media.util.formatDuration

private fun typeColor(type: PlaylistType) = if (type == PlaylistType.VIDEO) Lcars.Gold else Lcars.Ice

@Composable
fun PlaylistsScreen(
    c: AppController,
    compact: Boolean,
    onPlayed: (MediaItem) -> Unit,
    onOpenBuilder: (BuilderRequest) -> Unit,
    selectRequest: String?,
) {
    val playlists by c.playlists.playlists.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectRequest) { if (selectRequest != null) selectedId = selectRequest }
    val selected = playlists.firstOrNull { it.id == selectedId }
    val openNew: (PlaylistType) -> Unit = { onOpenBuilder(BuilderRequest(it)) }
    val arrange: (Playlist) -> Unit = { onOpenBuilder(BuilderRequest(it.type, it)) }

    if (compact) {
        if (selected == null) {
            PlaylistList(playlists, selectedId, Modifier.fillMaxSize(), { selectedId = it }, openNew)
        } else {
            PlaylistDetail(c, selected, Modifier.fillMaxSize(), onBack = { selectedId = null }, onPlayed = onPlayed, onArrange = arrange)
        }
    } else {
        Row(Modifier.fillMaxSize()) {
            PlaylistList(playlists, selectedId, Modifier.width(300.dp).fillMaxHeight(), { selectedId = it }, openNew)
            Spacer(Modifier.width(10.dp))
            if (selected != null) {
                PlaylistDetail(c, selected, Modifier.weight(1f).fillMaxHeight(), onBack = null, onPlayed = onPlayed, onArrange = arrange)
            } else {
                EmptyNote("Select a playlist, or create a new audio or video playlist", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    selectedId: String?,
    modifier: Modifier,
    onSelect: (String) -> Unit,
    onNew: (PlaylistType) -> Unit,
) {
    LcarsPanel("Playlists", Lcars.Butterscotch, modifier, fillContent = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LcarsPill("New audio", Lcars.Ice, Modifier.weight(1f), height = 32.dp) { onNew(PlaylistType.AUDIO) }
            LcarsPill("New video", Lcars.Gold, Modifier.weight(1f), height = 32.dp) { onNew(PlaylistType.VIDEO) }
        }
        Spacer(Modifier.height(8.dp))
        if (playlists.isEmpty()) SmallText("NO PLAYLISTS ON FILE")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(playlists, key = { _, it -> it.id }) { i, p ->
                val color = typeColor(p.type)
                val active = p.id == selectedId
                Row(
                    Modifier.fillMaxWidth().height(48.dp).enterSlide(i)
                        .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 4.dp, bottomEnd = 4.dp))
                        .background(if (active) color.copy(alpha = 0.25f) else Lcars.Black)
                        .clickable { onSelect(p.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(18.dp).fillMaxHeight().background(color))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(p.name.uppercase(), style = lcarsStyle(14.sp, if (active) Lcars.Gold else Lcars.Moonlight), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        SmallText("${p.type.name}  ·  ${p.entries.size} ITEMS")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetail(
    c: AppController,
    playlist: Playlist,
    modifier: Modifier,
    onBack: (() -> Unit)?,
    onPlayed: (MediaItem) -> Unit,
    onArrange: (Playlist) -> Unit,
) {
    val libraryItems by c.library.items.collectAsState()
    val resolved = remember(playlist, libraryItems) { playlist.entries.map { c.library.resolve(it) } }
    var renaming by remember(playlist.id) { mutableStateOf(false) }
    var confirmDelete by remember(playlist.id) { mutableStateOf(false) }
    val accent = typeColor(playlist.type)
    val playable = resolved.filterNotNull()

    LcarsPanel(playlist.name, accent, modifier, fillContent = true) {
        SmallText(
            "${playlist.type.name} PLAYLIST  ·  ${playlist.entries.size} ITEMS  ·  " +
                "${formatDuration(playlist.entries.sumOf { it.durationMs })}  ·  ${formatBytes(playlist.entries.sumOf { it.sizeBytes })}",
        )
        if (playlist.sync) SmallText("AUTO-SYNC: KEPT IDENTICAL ON EVERY LCARS DEVICE ON THIS NETWORK", Lcars.Sky)
        val missing = resolved.count { it == null }
        if (missing > 0) SmallText("$missing ITEMS NOT ON THIS DEVICE — RECEIVE THEM IN TRANSFER", Lcars.Mars)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            onBack?.let { LcarsPill("Back", Lcars.Gray, height = 32.dp, onClick = it) }
            LcarsPill("Play", accent, height = 32.dp, enabled = playable.isNotEmpty()) {
                c.playPlaylist(playlist, shuffle = false)
                onPlayed(playable.first())
            }
            LcarsPill("Shuffle", Lcars.Lilac, height = 32.dp, enabled = playable.isNotEmpty()) {
                c.playPlaylist(playlist, shuffle = true)
                onPlayed(playable.first())
            }
            LcarsPill("Arrange", Lcars.Gold, height = 32.dp) { onArrange(playlist) }
            LcarsPill("Rename", Lcars.Butterscotch, height = 32.dp) { renaming = true }
            LcarsPill(
                if (playlist.sync) "Auto-sync: on" else "Auto-sync: off",
                Lcars.Sky,
                height = 32.dp,
                selected = playlist.sync,
            ) { c.playlists.setSync(playlist.id, !playlist.sync) }
            LcarsPill(if (confirmDelete) "Confirm delete" else "Delete", Lcars.Mars, height = 32.dp) {
                if (confirmDelete) {
                    c.playlists.delete(playlist.id)
                    onBack?.invoke()
                } else {
                    confirmDelete = true
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (playlist.entries.isEmpty()) EmptyNote("Playlist empty. Add media from the Library with +")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(playlist.entries, key = { i, e -> "$i|${e.key}" }) { i, entry ->
                val item = resolved.getOrNull(i)
                EntryRow(
                    modifier = Modifier.enterSlide(i),
                    index = i,
                    entry = entry,
                    available = item != null,
                    isFirst = i == 0,
                    isLast = i == playlist.entries.lastIndex,
                    onPlay = {
                        if (item != null) {
                            val start = resolved.take(i).count { it != null }
                            c.playback.playList(playable, start)
                            onPlayed(item)
                        }
                    },
                    onUp = { c.playlists.move(playlist.id, i, i - 1) },
                    onDown = { c.playlists.move(playlist.id, i, i + 1) },
                    onRemove = { c.playlists.removeAt(playlist.id, i) },
                )
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = "Rename playlist",
            initial = playlist.name,
            confirm = "Rename",
            onConfirm = {
                c.playlists.rename(playlist.id, it)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }
}

@Composable
private fun EntryRow(
    modifier: Modifier,
    index: Int,
    entry: PlaylistEntry,
    available: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onPlay: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val color = if (available) kindColor(entry.kind) else Lcars.Dim
    Row(
        modifier.fillMaxWidth().height(64.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Lcars.Black)
            .clickable(enabled = available, onClick = onPlay),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp).fillMaxHeight().background(color), contentAlignment = Alignment.Center) {
            Text((index + 1).toString().padStart(2, '0'), style = lcarsStyle(16.sp, Lcars.Black))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Title large, artist on its own line underneath.
            Text(
                entry.title,
                style = lcarsStyle(20.sp, if (available) Lcars.Moonlight else Lcars.Gray, FontWeight.SemiBold, 0.6.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (available) displayArtist(entry.artist).uppercase() else "NOT ON THIS DEVICE  ·  ${formatBytes(entry.sizeBytes)}",
                style = lcarsStyle(14.sp, if (available) color else Lcars.Mars, FontWeight.Medium, 1.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (available) {
            Text(formatDuration(entry.durationMs), style = lcarsStyle(13.sp, Lcars.Gray), modifier = Modifier.padding(end = 10.dp))
        }
        LcarsPill("Up", Lcars.Bluey, height = 28.dp, enabled = !isFirst, roundRight = false, onClick = onUp)
        Spacer(Modifier.width(3.dp))
        LcarsPill("Dn", Lcars.Bluey, height = 28.dp, enabled = !isLast, roundLeft = false, roundRight = false, onClick = onDown)
        Spacer(Modifier.width(3.dp))
        LcarsPill("Del", Lcars.Mars, height = 28.dp, roundLeft = false, onClick = onRemove)
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    LcarsDialog(title, Lcars.Butterscotch, onDismiss) {
        LcarsTextField(name, { name = it }, "Name", Modifier.fillMaxWidth(), onDone = { if (name.isNotBlank()) onConfirm(name) })
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LcarsPill(confirm, Lcars.Tangerine, enabled = name.isNotBlank()) { onConfirm(name) }
            LcarsPill("Cancel", Lcars.Gray, onClick = onDismiss)
        }
    }
}
