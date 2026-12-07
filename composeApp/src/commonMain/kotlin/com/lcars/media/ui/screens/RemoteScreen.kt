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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.lcars.media.model.MediaKind
import com.lcars.media.model.PlaylistType
import com.lcars.media.sync.RemoteDevice
import com.lcars.media.sync.Via
import com.lcars.media.ui.components.EmptyNote
import com.lcars.media.ui.components.LcarsPanel
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsRadialVisualizer
import com.lcars.media.ui.components.LcarsScrubBar
import com.lcars.media.ui.components.LcarsTextField
import com.lcars.media.ui.components.LcarsVolumeMeter
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.components.enterSlide
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.kindColor
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatDuration

/** Use this device as a remote for another LCARS device: see what it plays, control it, start something on it. */
@Composable
fun RemoteScreen(c: AppController, compact: Boolean) {
    val discovered by c.platform.discovery.devices.collectAsState()
    val linked by c.transfer.linked.collectAsState()
    val target by c.remote.target.collectAsState()
    val settings by c.settings.collectAsState()
    val devices = remember(discovered, linked) {
        (discovered + listOfNotNull(linked?.takeIf { it.via != Via.WIFI })).distinctBy { it.id }
    }
    DisposableEffect(target) {
        c.remote.startPolling()
        onDispose { c.remote.stopPolling() }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("CONTROL", style = lcarsStyle(15.sp, Lcars.Sky), modifier = Modifier.padding(end = 4.dp))
            if (devices.isEmpty()) {
                SmallText("SEARCHING… OPEN LCARS MEDIA ON ANOTHER DEVICE ON THIS NETWORK")
            }
            devices.forEach { d ->
                LcarsPill(d.name, Lcars.Sky, selected = target?.id == d.id, height = 32.dp) { c.remote.select(d) }
            }
            Spacer(Modifier.width(16.dp))
            LcarsPill(
                if (settings.allowRemoteControl) "This device: remote allowed" else "This device: remote blocked",
                if (settings.allowRemoteControl) Lcars.Ice else Lcars.Mars,
                height = 32.dp,
            ) { c.updateSettings { it.copy(allowRemoteControl = !it.allowRemoteControl) } }
        }

        val t = target
        if (t == null) {
            EmptyNote("Choose a device above to control it: a PC or another phone running LCARS Media.")
            return@Column
        }
        RemotePanel(c, t, compact)
        PlayOnPanel(c, t, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun RemotePanel(c: AppController, target: RemoteDevice, compact: Boolean) {
    val state by c.remote.state.collectAsState()
    val error by c.remote.error.collectAsState()
    val s = state
    val color = s?.kind?.let { kindColor(it) } ?: Lcars.Sky

    LcarsPanel(
        "Remote: ${target.name}",
        Lcars.Sky,
        Modifier.fillMaxWidth(),
        actions = { LcarsPill("Disconnect", Lcars.Gray, height = 24.dp) { c.remote.release() } },
    ) {
        error?.let { SmallText("ALERT: ${it.uppercase()}", Lcars.Mars, Modifier.padding(bottom = 6.dp)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            LcarsRadialVisualizer(s?.isPlaying == true, color, Modifier.size(if (compact) 84.dp else 120.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                if (s == null || s.title.isBlank()) {
                    Text("NOTHING PLAYING", style = lcarsStyle(if (compact) 20.sp else 28.sp, Lcars.Gray))
                    SmallText("START SOMETHING FROM THE LIST BELOW")
                } else {
                    SmallText("${s.kind?.label?.uppercase() ?: ""}  ·  ITEM ${s.index + 1} OF ${s.queueSize}  ·  ${if (s.isPlaying) "PLAYING" else "PAUSED"}", color)
                    Text(
                        s.title,
                        style = lcarsStyle(if (compact) 22.sp else 32.sp, Lcars.Moonlight, FontWeight.SemiBold, 1.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(s.artist.ifBlank { "Unknown artist" }.uppercase(), style = lcarsStyle(15.sp, Lcars.Ice), maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        LcarsScrubBar(s?.positionMs ?: 0, s?.durationMs ?: 0, color) { c.remote.command("seek", it) }
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(s?.positionMs ?: 0, blankWhenZero = false), style = lcarsStyle(13.sp, color))
            Spacer(Modifier.weight(1f))
            Text(formatDuration(s?.durationMs ?: 0), style = lcarsStyle(13.sp, Lcars.Gray))
        }
        Spacer(Modifier.height(6.dp))
        val enabled = s != null && s.title.isNotBlank()
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LcarsPill("Prev", Lcars.Bluey, height = 42.dp, enabled = enabled, roundRight = false) { c.remote.command("prev") }
            LcarsPill("−30 s", Lcars.Violet, height = 42.dp, enabled = enabled, roundLeft = false, roundRight = false) { c.remote.command("skip", -30_000) }
            LcarsPill(
                if (s?.isPlaying == true) "Pause" else "Play",
                Lcars.Gold,
                Modifier.width(120.dp),
                height = 42.dp,
                enabled = enabled,
                roundLeft = false,
                roundRight = false,
            ) { c.remote.command("toggle") }
            LcarsPill("+30 s", Lcars.Violet, height = 42.dp, enabled = enabled, roundLeft = false, roundRight = false) { c.remote.command("skip", 30_000) }
            LcarsPill("Next", Lcars.Bluey, height = 42.dp, enabled = enabled, roundLeft = false) { c.remote.command("next") }
            Spacer(Modifier.width(12.dp))
            LcarsPill("Shuffle", Lcars.Gray, height = 32.dp, selected = s?.shuffle == true, roundRight = false) { c.remote.command("shuffle") }
            LcarsPill("Repeat", Lcars.Gray, height = 32.dp, selected = s?.repeat == true, roundLeft = false) { c.remote.command("repeat") }
            Spacer(Modifier.width(10.dp))
            Text("VOL ${s?.volume ?: 0}", style = lcarsStyle(13.sp, Lcars.Gray))
            Spacer(Modifier.width(6.dp))
            LcarsVolumeMeter(s?.volume ?: 0, { c.remote.commandDebounced("volume", it.toLong()) })
        }
    }
}

@Composable
private fun PlayOnPanel(c: AppController, target: RemoteDevice, modifier: Modifier) {
    val items by c.remote.library.collectAsState()
    val lists by c.remote.playlists.collectAsState()
    var kind by remember { mutableStateOf(MediaKind.MUSIC) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, kind, query) {
        items.filter { it.kind == kind && (query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true)) }
    }

    LcarsPanel(
        "Play on ${target.name}",
        Lcars.Butterscotch,
        modifier,
        fillContent = true,
        actions = { LcarsPill("Refresh", Lcars.Bluey, height = 24.dp) { c.remote.refreshLibrary() } },
    ) {
        if (lists.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallText("PLAYLISTS", Lcars.Butterscotch, Modifier.padding(end = 4.dp))
                lists.forEach { p ->
                    LcarsPill(p.name, if (p.type == PlaylistType.VIDEO) Lcars.Gold else Lcars.Ice, height = 30.dp) {
                        c.remote.playPlaylist(p.id, shuffle = false)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MediaKind.entries.forEach { k ->
                    LcarsPill(k.label, kindColor(k), selected = k == kind, height = 30.dp) { kind = k }
                }
            }
            LcarsTextField(query, { query = it }, "Search", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        if (filtered.isEmpty()) {
            SmallText(if (items.isEmpty()) "LOADING LIBRARY… PRESS REFRESH IF THIS STAYS EMPTY" else "NOTHING IN ${kind.label.uppercase()}")
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(filtered, key = { _, it -> it.id }) { i, item ->
                val color = kindColor(item.kind)
                Row(
                    Modifier.fillMaxWidth().height(46.dp).enterSlide(i)
                        .clip(RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp, topEnd = 3.dp, bottomEnd = 3.dp))
                        .background(Lcars.Black)
                        .clickable { c.remote.play(filtered, i) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(16.dp).fillMaxHeight().background(color))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(item.title, style = lcarsStyle(14.sp, Lcars.Moonlight, FontWeight.SemiBold, 0.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        SmallText(item.artist.ifBlank { item.kind.label }.uppercase())
                    }
                    SmallText(formatDuration(item.durationMs), modifier = Modifier.padding(end = 8.dp))
                    LcarsPill("Play there", color, height = 28.dp) { c.remote.play(filtered, i) }
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
    }
}
