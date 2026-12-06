package com.lcars.media.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.model.MediaKind
import com.lcars.media.player.PlayerState
import com.lcars.media.ui.components.EmptyNote
import com.lcars.media.ui.components.LcarsDataCascade
import com.lcars.media.ui.components.LcarsPanel
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsSeekBar
import com.lcars.media.ui.components.LcarsSpectrum
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.kindColor
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatDuration
import kotlin.math.abs

@Composable
fun NowPlayingScreen(c: AppController, compact: Boolean) {
    val s by c.playback.state.collectAsState()
    val cur = s.current
    if (cur == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("NO MEDIA LOADED", style = lcarsStyle(30.sp, Lcars.Lilac))
            Spacer(Modifier.height(8.dp))
            SmallText("SELECT A RECORD IN THE LIBRARY OR PLAY A PLAYLIST")
            s.error?.let {
                Spacer(Modifier.height(16.dp))
                EmptyNote("Alert: $it", color = Lcars.Mars)
            }
        }
        return
    }
    val color = kindColor(cur.kind)
    val isVideo = cur.kind == MediaKind.VIDEO

    Column(Modifier.fillMaxSize()) {
        if (isVideo) {
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier.fillMaxWidth().weight(1f).clip(shape).background(Lcars.Black).border(1.dp, color.copy(alpha = 0.5f), shape),
            ) {
                c.platform.VideoSurface(Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(8.dp))
            Text(cur.title.uppercase(), style = lcarsStyle(18.sp, color), maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    SmallText("${cur.kind.label.uppercase()}  ·  ITEM ${s.index + 1} OF ${s.queue.size}", color)
                    Spacer(Modifier.height(6.dp))
                    Text(cur.title, style = lcarsStyle(if (compact) 24.sp else 36.sp, Lcars.Moonlight), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(cur.artist.ifBlank { "Unknown artist" }.uppercase(), style = lcarsStyle(16.sp, Lcars.Ice), maxLines = 1)
                    if (cur.album.isNotBlank()) Text(cur.album.uppercase(), style = lcarsStyle(13.sp, Lcars.Gray), maxLines = 1)
                    Spacer(Modifier.height(18.dp))
                    LcarsSpectrum(s.isPlaying, color, Modifier.fillMaxWidth().height(if (compact) 64.dp else 120.dp))
                }
                if (!compact) {
                    Spacer(Modifier.width(16.dp))
                    LcarsDataCascade(Modifier.width(160.dp).fillMaxHeight(), color)
                }
            }
        }

        s.error?.let { SmallText("ALERT: ${it.uppercase()}", Lcars.Mars) }
        Spacer(Modifier.height(6.dp))
        LcarsSeekBar(s.positionMs, s.durationMs, color) { c.playback.seekTo(it) }
        Spacer(Modifier.height(6.dp))

        val skips = cur.kind.isSpoken || isVideo
        val skipBack = if (isVideo) 10_000L else 30_000L
        val skipFwd = if (isVideo) 10_000L else 30_000L
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LcarsPill("Prev", Lcars.Bluey, roundRight = false) { c.playback.previous() }
            if (skips) LcarsPill("-${skipBack / 1000}s", Lcars.Violet, roundLeft = false, roundRight = false) { c.playback.skip(-skipBack) }
            LcarsPill(if (s.isPlaying) "Pause" else "Play", Lcars.Gold, Modifier.width(120.dp), roundLeft = false, roundRight = false) {
                c.playback.toggle()
            }
            if (skips) LcarsPill("+${skipFwd / 1000}s", Lcars.Violet, roundLeft = false, roundRight = false) { c.playback.skip(skipFwd) }
            LcarsPill("Next", Lcars.Bluey, roundLeft = false) { c.playback.next() }
        }

        if (cur.kind.isSpoken) {
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallText("SPEED", Lcars.Peach, Modifier.padding(end = 6.dp))
                listOf(0.8f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { rate ->
                    LcarsPill("${rate}x", Lcars.Peach, selected = abs(s.speed - rate) < 0.01f, height = 28.dp) { c.playback.setSpeed(rate) }
                }
            }
        }

        if (s.queue.size > 1 && !(compact && isVideo)) {
            Spacer(Modifier.height(8.dp))
            QueuePanel(s, Modifier.fillMaxWidth().heightIn(max = if (compact) 150.dp else 190.dp)) { c.playback.playAt(it) }
        }
    }
}

@Composable
private fun QueuePanel(s: PlayerState, modifier: Modifier, onSelect: (Int) -> Unit) {
    LcarsPanel("Queue", Lcars.Lilac, modifier, fillContent = true) {
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(s.queue) { i, item ->
                val active = i == s.index
                Row(
                    Modifier.fillMaxWidth().height(30.dp).clickable { onSelect(i) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        (i + 1).toString().padStart(2, '0'),
                        style = lcarsStyle(13.sp, if (active) Lcars.Gold else Lcars.Lilac),
                        modifier = Modifier.width(36.dp),
                    )
                    Text(
                        item.title,
                        style = lcarsStyle(13.sp, if (active) Lcars.Gold else Lcars.Moonlight, FontWeight.Medium, 0.4.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    SmallText(formatDuration(item.durationMs))
                }
            }
        }
    }
}
