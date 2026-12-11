package com.lcars.media.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.model.Playlist
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PlaylistType
import com.lcars.media.model.toEntry
import com.lcars.media.ui.PlatformBackHandler
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsTextField
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.kindColor
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatDuration
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Open the builder for a new playlist of [type], or to arrange [existing]. */
data class BuilderRequest(val type: PlaylistType, val existing: Playlist? = null)

/** What is being dragged: a library item (to add) or a playlist row (to move). */
private class DragState {
    var fromLibrary by mutableStateOf<MediaItem?>(null)
    var fromIndex by mutableStateOf<Int?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    var label by mutableStateOf("")
    var color by mutableStateOf(Color.White)
    var insertIndex by mutableStateOf<Int?>(null)
    val active: Boolean get() = fromLibrary != null || fromIndex != null

    fun clear() {
        fromLibrary = null
        fromIndex = null
        insertIndex = null
    }
}

/** Layout positions, all measured relative to the builder window. */
private class Geometry {
    var root: LayoutCoordinates? = null
    var list: LayoutCoordinates? = null

    fun toRoot(from: LayoutCoordinates?, local: Offset): Offset? {
        val r = root ?: return null
        val f = from ?: return null
        if (!r.isAttached || !f.isAttached) return null
        return r.localPositionOf(f, local)
    }
}

private class CoordRef {
    var coords: LayoutCoordinates? = null
}

/**
 * Drag-and-drop playlist builder: the library on one side, the playlist on the other.
 * Drag items across to add them, drag rows by their handle to re-order, or press + to add to the end.
 * On a phone, press and hold an item to pick it up (a quick swipe still scrolls the list).
 */
@Composable
fun PlaylistBuilder(c: AppController, request: BuilderRequest, compact: Boolean, onClose: (savedId: String?) -> Unit) {
    val library by c.library.items.collectAsState()
    val existing = request.existing
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: request.type) }
    val entries = remember { mutableStateListOf<PlaylistEntry>().apply { existing?.entries?.let { addAll(it) } } }
    var kind by remember { mutableStateOf(if (type == PlaylistType.VIDEO) MediaKind.VIDEO else MediaKind.MUSIC) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val drag = remember { DragState() }
    val geo = remember { Geometry() }
    val listState = rememberLazyListState()
    val touch = c.platform.isTouch

    PlatformBackHandler(enabled = true) { onClose(null) }

    val kinds = if (type == PlaylistType.VIDEO) listOf(MediaKind.VIDEO) else listOf(MediaKind.MUSIC, MediaKind.PODCAST, MediaKind.AUDIOBOOK)
    val shown = remember(library, kind, query) {
        library.filter { it.kind == kind && (query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)) }
    }
    val addedKeys = entries.map { it.key }.toSet()

    fun add(item: MediaItem, at: Int = entries.size) {
        val e = item.toEntry()
        if (entries.any { it.key == e.key }) {
            message = "Already in the playlist: ${item.title}"
            return
        }
        entries.add(at.coerceIn(0, entries.size), e)
        message = null
    }

    fun insertIndexAt(p: Offset): Int? {
        val r = geo.root ?: return null
        val l = geo.list ?: return null
        if (!r.isAttached || !l.isAttached) return null
        val bounds = r.localBoundingBoxOf(l)
        if (!bounds.contains(p)) return null
        val y = p.y - bounds.top
        val visible = listState.layoutInfo.visibleItemsInfo
        for (info in visible) {
            if (y < info.offset + info.size / 2f) return info.index
        }
        return ((visible.lastOrNull()?.index ?: -1) + 1).coerceAtMost(entries.size)
    }

    fun movePointer(p: Offset) {
        drag.pointer = p
        drag.insertIndex = insertIndexAt(p)
    }

    fun drop() {
        val at = drag.insertIndex
        val fromLib = drag.fromLibrary
        val from = drag.fromIndex
        if (at != null) {
            if (fromLib != null) {
                add(fromLib, at)
            } else if (from != null && from in entries.indices) {
                val to = if (at > from) at - 1 else at
                if (to != from) entries.add(to.coerceIn(0, entries.size - 1), entries.removeAt(from))
            }
        }
        drag.clear()
    }

    // While dragging near the top or bottom of the playlist, scroll it.
    LaunchedEffect(drag.active) {
        while (drag.active) {
            val r = geo.root
            val l = geo.list
            if (r != null && l != null && r.isAttached && l.isAttached) {
                val b = r.localBoundingBoxOf(l)
                val p = drag.pointer
                val edge = 48f
                if (p.x in b.left..b.right) {
                    when {
                        p.y in (b.top - edge)..(b.top + edge) -> listState.scrollBy(-14f)
                        p.y in (b.bottom - edge)..(b.bottom + edge) -> listState.scrollBy(14f)
                    }
                    movePointer(p)
                }
            }
            delay(16)
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .pointerInput(Unit) { detectTapGestures { } } // keep clicks off the screen underneath
            .onGloballyPositioned { geo.root = it },
    ) {
        val windowShape = RoundedCornerShape(topStart = 30.dp, bottomStart = 30.dp, topEnd = 6.dp, bottomEnd = 6.dp)
        Column(
            Modifier.fillMaxSize().padding(if (compact) 4.dp else 28.dp)
                .clip(windowShape).background(Lcars.Black).border(2.dp, Lcars.Butterscotch, windowShape)
                .padding(if (compact) 8.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // ── Title bar ──
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(30.dp).fillMaxHeight().clip(RoundedCornerShape(topStart = 17.dp, bottomStart = 17.dp)).background(Lcars.Butterscotch))
                Text(
                    if (existing != null) "ARRANGE PLAYLIST" else "PLAYLIST BUILDER",
                    style = lcarsStyle(if (compact) 18.sp else 26.sp, Lcars.Butterscotch, FontWeight.Bold, 3.sp),
                    modifier = Modifier.padding(horizontal = 10.dp),
                    maxLines = 1,
                )
                Box(Modifier.weight(1f).height(10.dp).background(Lcars.Butterscotch.copy(alpha = 0.35f)))
                Spacer(Modifier.width(8.dp))
                LcarsPill("Cancel", Lcars.Gray, height = 34.dp, roundRight = false) { onClose(null) }
                Spacer(Modifier.width(3.dp))
                LcarsPill("Save", Lcars.Gold, height = 34.dp, roundLeft = false, enabled = entries.isNotEmpty() || existing != null) {
                    val id = if (existing != null) {
                        c.playlists.setContents(existing.id, name, entries.toList())
                        existing.id
                    } else {
                        c.playlists.createFromEntries(name.ifBlank { "New ${type.name.lowercase()} playlist" }, type, entries.toList()).id
                    }
                    onClose(id)
                }
            }

            // ── Name and type ──
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LcarsTextField(name, { name = it }, "Playlist name", Modifier.weight(1f))
                if (existing == null) {
                    LcarsPill("Audio", Lcars.Ice, selected = type == PlaylistType.AUDIO, height = 34.dp, roundRight = false) {
                        if (type != PlaylistType.AUDIO) {
                            type = PlaylistType.AUDIO
                            kind = MediaKind.MUSIC
                        }
                    }
                    LcarsPill("Video", Lcars.Gold, selected = type == PlaylistType.VIDEO, height = 34.dp, roundLeft = false) {
                        if (type != PlaylistType.VIDEO) {
                            type = PlaylistType.VIDEO
                            kind = MediaKind.VIDEO
                        }
                    }
                }
            }
            SmallText(
                message?.uppercase()
                    ?: if (touch) "PRESS AND HOLD AN ITEM, THEN DRAG IT INTO THE PLAYLIST  ·  OR TAP +  ·  DRAG A ROW BY ITS NUMBER TO RE-ORDER"
                    else "DRAG ITEMS INTO THE PLAYLIST  ·  OR PRESS +  ·  DRAG A ROW BY ITS NUMBER TO RE-ORDER",
                if (message != null) Lcars.Peach else Lcars.Gray,
            )

            // ── Library and playlist panes ──
            val libraryPane: @Composable (Modifier) -> Unit = { m ->
                Pane("Library", Lcars.Ice, m) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        kinds.forEach { k ->
                            LcarsPill(k.label, kindColor(k), selected = k == kind, height = 28.dp) { kind = k }
                        }
                        LcarsTextField(query, { query = it }, "Search", Modifier.width(if (compact) 140.dp else 220.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    if (shown.isEmpty()) SmallText("NOTHING IN ${kind.label.uppercase()}")
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(shown, key = { _, it -> it.id }) { _, item ->
                            LibraryRow(
                                item = item,
                                added = item.key in addedKeys,
                                touch = touch,
                                geo = geo,
                                onDragStart = { p ->
                                    drag.fromLibrary = item
                                    drag.label = item.title
                                    drag.color = kindColor(item.kind)
                                    movePointer(p)
                                },
                                onDrag = { delta -> movePointer(drag.pointer + delta) },
                                onDrop = { drop() },
                                onCancel = { drag.clear() },
                                onAdd = { add(item) },
                            )
                        }
                    }
                }
            }
            val playlistPane: @Composable (Modifier) -> Unit = { m ->
                val over = drag.insertIndex != null
                Pane(
                    "${if (existing != null) existing.name else name.ifBlank { "New playlist" }}  ·  ${entries.size} ITEMS  ·  ${formatDuration(entries.sumOf { it.durationMs })}",
                    if (over) Lcars.Gold else Lcars.Butterscotch,
                    m,
                ) {
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        LazyColumn(
                            Modifier.fillMaxSize().onGloballyPositioned { geo.list = it },
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(entries, key = { _, e -> e.key }) { index, entry ->
                                EntryBuilderRow(
                                    index = index,
                                    entry = entry,
                                    available = c.library.resolve(entry) != null,
                                    beingDragged = drag.fromIndex == index,
                                    lineAbove = drag.insertIndex == index,
                                    lineBelow = drag.insertIndex == entries.size && index == entries.lastIndex,
                                    geo = geo,
                                    onDragStart = { p ->
                                        drag.fromIndex = index
                                        drag.label = entry.title
                                        drag.color = kindColor(entry.kind)
                                        movePointer(p)
                                    },
                                    onDrag = { delta -> movePointer(drag.pointer + delta) },
                                    onDrop = { drop() },
                                    onCancel = { drag.clear() },
                                    onRemove = { entries.removeAt(index) },
                                )
                            }
                        }
                        if (entries.isEmpty()) {
                            Text(
                                if (touch) "HOLD AN ITEM ON THE LEFT\nAND DRAG IT HERE" else "DRAG ITEMS HERE",
                                style = lcarsStyle(20.sp, if (over) Lcars.Gold else Lcars.Gray, FontWeight.SemiBold, 3.sp),
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    }
                }
            }
            if (compact) {
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    libraryPane(Modifier.fillMaxWidth().weight(1f))
                    playlistPane(Modifier.fillMaxWidth().weight(1f))
                }
            } else {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    libraryPane(Modifier.weight(1f).fillMaxHeight())
                    playlistPane(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        // The item following the pointer while dragging.
        if (drag.active) {
            Row(
                Modifier
                    .offset { IntOffset((drag.pointer.x - 24.dp.toPx()).roundToInt(), (drag.pointer.y - 22.dp.toPx()).roundToInt()) }
                    .width(300.dp)
                    .height(44.dp)
                    .graphicsLayer { alpha = 0.92f }
                    .clip(RoundedCornerShape(22.dp))
                    .background(drag.color),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    drag.label.uppercase(),
                    style = lcarsStyle(16.sp, Lcars.Black, FontWeight.Bold, 1.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            }
        }
    }
}

@Composable
private fun Pane(title: String, accent: Color, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    Column(modifier.clip(shape).background(Lcars.Panel).border(2.dp, accent.copy(alpha = 0.6f), shape)) {
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(26.dp).fillMaxHeight().background(accent))
            Text(title.uppercase(), style = lcarsStyle(15.sp, accent), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp))
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(8.dp), content = content)
    }
}

/** Drag source: mouse drags straight away; touch needs a long press so the list can still scroll. */
private fun Modifier.dragSource(
    touch: Boolean,
    key: Any,
    ref: CoordRef,
    geo: Geometry,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
): Modifier = this
    .onGloballyPositioned { ref.coords = it }
    .pointerInput(key, touch) {
        val start: (Offset) -> Unit = { local -> geo.toRoot(ref.coords, local)?.let(onDragStart) }
        if (touch) {
            detectDragGesturesAfterLongPress(onDragStart = start, onDragEnd = onDrop, onDragCancel = onCancel) { change, amount ->
                change.consume()
                onDrag(amount)
            }
        } else {
            detectDragGestures(onDragStart = start, onDragEnd = onDrop, onDragCancel = onCancel) { change, amount ->
                change.consume()
                onDrag(amount)
            }
        }
    }

@Composable
private fun LibraryRow(
    item: MediaItem,
    added: Boolean,
    touch: Boolean,
    geo: Geometry,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onAdd: () -> Unit,
) {
    val color = kindColor(item.kind)
    val ref = remember { CoordRef() }
    Row(
        Modifier.fillMaxWidth().height(58.dp)
            .clip(RoundedCornerShape(topStart = 29.dp, bottomStart = 29.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(Lcars.Black)
            .graphicsLayer { alpha = if (added) 0.55f else 1f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().dragSource(touch, item.id, ref, geo, onDragStart, onDrag, onDrop, onCancel),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(18.dp).fillMaxHeight().background(color))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(item.title, style = lcarsStyle(19.sp, Lcars.Moonlight, FontWeight.SemiBold, 0.6.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (added) "IN PLAYLIST" else displayArtist(item.artist, item.album).uppercase(),
                    style = lcarsStyle(13.sp, if (added) Lcars.Gold else color, FontWeight.Medium, 1.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SmallText(formatDuration(item.durationMs), modifier = Modifier.padding(end = 6.dp))
        }
        LcarsPill("+", Lcars.Gray, height = 30.dp, enabled = !added, onClick = onAdd)
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun EntryBuilderRow(
    index: Int,
    entry: PlaylistEntry,
    available: Boolean,
    beingDragged: Boolean,
    lineAbove: Boolean,
    lineBelow: Boolean,
    geo: Geometry,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
) {
    val color = if (available) kindColor(entry.kind) else Lcars.Dim
    val ref = remember { CoordRef() }
    val gold = Lcars.Gold
    Row(
        Modifier.fillMaxWidth().height(58.dp)
            .drawWithContent {
                drawContent()
                val h = 3.dp.toPx()
                if (lineAbove) drawRect(gold, Offset(0f, -h - 0.5f.dp.toPx()), Size(size.width, h))
                if (lineBelow) drawRect(gold, Offset(0f, size.height + 0.5f.dp.toPx()), Size(size.width, h))
            }
            .graphicsLayer { alpha = if (beingDragged) 0.35f else 1f }
            .clip(RoundedCornerShape(4.dp))
            .background(Lcars.Black),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Drag handle: the number block and the three-line grip.
        Row(
            Modifier.fillMaxHeight().dragSource(false, "row-$index-${entry.key}", ref, geo, onDragStart, onDrag, onDrop, onCancel),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(44.dp).fillMaxHeight().background(color), contentAlignment = Alignment.Center) {
                Text((index + 1).toString().padStart(2, '0'), style = lcarsStyle(15.sp, Lcars.Black))
            }
            Canvas(Modifier.width(34.dp).height(22.dp)) {
                val t = 3.dp.toPx()
                for (i in 0..2) {
                    val y = i * (size.height - t) / 2f
                    drawRect(Lcars.Gray, Offset(size.width * 0.22f, y), Size(size.width * 0.56f, t))
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(entry.title, style = lcarsStyle(19.sp, if (available) Lcars.Moonlight else Lcars.Gray, FontWeight.SemiBold, 0.6.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (available) displayArtist(entry.artist).uppercase() else "NOT ON THIS DEVICE",
                style = lcarsStyle(13.sp, if (available) color else Lcars.Mars, FontWeight.Medium, 1.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SmallText(formatDuration(entry.durationMs), modifier = Modifier.padding(end = 6.dp))
        LcarsPill("Del", Lcars.Mars, height = 30.dp, onClick = onRemove)
        Spacer(Modifier.width(8.dp))
    }
}
