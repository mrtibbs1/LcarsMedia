package com.lcars.media.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.player.PlayerState
import com.lcars.media.ui.components.EmptyNote
import com.lcars.media.ui.components.LcarsCornerBrackets
import com.lcars.media.ui.components.LcarsDataCascade
import com.lcars.media.ui.components.LcarsPanel
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsRadialVisualizer
import com.lcars.media.ui.components.LcarsScrubBar
import com.lcars.media.ui.components.LcarsVolumeMeter
import com.lcars.media.ui.components.LcarsWaveformSeek
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.components.enterSlide
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.kindColor
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatDuration
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun NowPlayingScreen(c: AppController, compact: Boolean, onFullscreen: () -> Unit) {
    val s by c.playback.state.collectAsState()
    val cur = s.current
    if (cur == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("NO MEDIA LOADED", style = lcarsStyle(34.sp, Lcars.Lilac))
            Spacer(Modifier.height(8.dp))
            SmallText("SELECT A RECORD IN THE LIBRARY OR PLAY A PLAYLIST")
            s.error?.let {
                Spacer(Modifier.height(16.dp))
                EmptyNote("Alert: $it", color = Lcars.Mars)
            }
        }
        return
    }
    if (cur.kind == MediaKind.VIDEO) {
        VideoPlayer(c, s, fullscreen = false, onToggleFullscreen = onFullscreen, modifier = Modifier.fillMaxSize())
    } else {
        AudioPlayer(c, s, cur, compact)
    }
}

// ── Audio ──────────────────────────────────────────────────────────────────────

@Composable
private fun AudioPlayer(c: AppController, s: PlayerState, cur: MediaItem, compact: Boolean) {
    val color = kindColor(cur.kind)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (compact) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                LcarsRadialVisualizer(s.isPlaying, color, Modifier.weight(1f, fill = false).heightIn(max = 240.dp).aspectRatio(1f))
                Spacer(Modifier.height(8.dp))
                TrackInfo(cur, s, color, compact = true)
            }
        } else {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                LcarsRadialVisualizer(s.isPlaying, color, Modifier.fillMaxHeight().widthIn(max = 320.dp).aspectRatio(1f, matchHeightConstraintsFirst = true))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrackInfo(cur, s, color, compact = false)
                    UpNext(c, s)
                }
                LcarsDataCascade(Modifier.width(130.dp).fillMaxHeight(), color, rows = 12)
            }
        }

        if (s.error != null) SmallText("ALERT: ${s.error.uppercase()}", Lcars.Mars)
        LcarsWaveformSeek(s.positionMs, s.durationMs, color, Modifier.fillMaxWidth()) { c.playback.seekTo(it) }
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(s.positionMs, blankWhenZero = false), style = lcarsStyle(14.sp, color))
            Spacer(Modifier.weight(1f))
            Text(formatDuration(s.durationMs), style = lcarsStyle(14.sp, Lcars.Gray))
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LcarsPill("Prev", Lcars.Bluey, height = 44.dp, roundRight = false) { c.playback.previous() }
            LcarsPill("−30 s", Lcars.Violet, height = 44.dp, roundLeft = false, roundRight = false) { c.playback.skip(-30_000) }
            LcarsPill(if (s.isPlaying) "Pause" else "Play", Lcars.Gold, Modifier.width(130.dp), height = 44.dp, roundLeft = false, roundRight = false) {
                c.playback.toggle()
            }
            LcarsPill("+30 s", Lcars.Violet, height = 44.dp, roundLeft = false, roundRight = false) { c.playback.skip(30_000) }
            LcarsPill("Next", Lcars.Bluey, height = 44.dp, roundLeft = false) { c.playback.next() }
            Spacer(Modifier.width(14.dp))
            LcarsPill("Shuffle", Lcars.Gray, height = 34.dp, selected = s.shuffle, roundRight = false) { c.playback.toggleShuffle() }
            LcarsPill("Repeat", Lcars.Gray, height = 34.dp, selected = s.repeat, roundLeft = false) { c.playback.toggleRepeat() }
            Spacer(Modifier.width(10.dp))
            Text("VOL ${s.volume}", style = lcarsStyle(13.sp, Lcars.Gray))
            Spacer(Modifier.width(6.dp))
            LcarsVolumeMeter(s.volume, { c.playback.setVolume(it) })
        }

        if (cur.kind.isSpoken) {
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
        if (compact && s.queue.size > 1) {
            UpNext(c, s, Modifier.heightIn(max = 130.dp))
        }
    }
}

@Composable
private fun TrackInfo(cur: MediaItem, s: PlayerState, color: Color, compact: Boolean) {
    Column(horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start) {
        SmallText("${cur.kind.label.uppercase()}  ·  ITEM ${s.index + 1} OF ${s.queue.size}", color)
        Spacer(Modifier.height(4.dp))
        Text(
            cur.title,
            style = lcarsStyle(if (compact) 26.sp else 46.sp, Lcars.Moonlight, FontWeight.SemiBold, 1.sp),
            maxLines = if (compact) 2 else 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(cur.artist.ifBlank { "Unknown artist" }.uppercase(), style = lcarsStyle(18.sp, Lcars.Ice), maxLines = 1)
        if (cur.album.isNotBlank()) Text(cur.album.uppercase(), style = lcarsStyle(14.sp, Lcars.Gray), maxLines = 1)
    }
}

@Composable
private fun UpNext(c: AppController, s: PlayerState, modifier: Modifier = Modifier) {
    val upcoming = s.queue.withIndex().drop(s.index + 1).take(if (s.shuffle) 0 else 4)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (s.shuffle) "SHUFFLE ON" else if (upcoming.isEmpty()) "END OF QUEUE" else "UP NEXT",
            style = lcarsStyle(13.sp, Lcars.Lilac, FontWeight.SemiBold, 3.sp),
            modifier = Modifier.padding(top = 10.dp),
        )
        upcoming.forEachIndexed { n, (i, item) ->
            Row(
                Modifier.fillMaxWidth().height(36.dp).enterSlide(n)
                    .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(Lcars.Panel)
                    .clickable { c.playback.playAt(i) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(14.dp).fillMaxHeight().background(Lcars.Lilac))
                Text(
                    item.title,
                    style = lcarsStyle(15.sp, Lcars.Moonlight, FontWeight.Medium, 0.6.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                )
                SmallText(formatDuration(item.durationMs), modifier = Modifier.padding(end = 10.dp))
            }
        }
    }
}

// ── Video ──────────────────────────────────────────────────────────────────────

/**
 * Video in an LCARS frame: corner brackets, readouts and controls that fade away after a few seconds
 * without mouse movement or touch, and come back as soon as you move or tap.
 */
@Composable
fun VideoPlayer(
    c: AppController,
    s: PlayerState,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cur = s.current ?: return
    var activity by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(activity, s.isPlaying) {
        visible = true
        if (s.isPlaying) {
            delay(2_500)
            visible = false
        }
    }
    val overlay by animateFloatAsState(if (visible) 1f else 0f, tween(450))
    val shape = RoundedCornerShape(if (fullscreen) 0.dp else 8.dp)
    val ext = cur.fileName.substringAfterLast('.', "").uppercase()

    Box(
        modifier.clip(shape).background(Lcars.Black)
            .then(if (fullscreen) Modifier else Modifier.border(1.dp, Color(0xFF3A3150), shape))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        activity++
                    }
                }
            },
    ) {
        c.platform.VideoSurface(Modifier.fillMaxSize())

        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f + 0.65f * overlay }) {
            LcarsCornerBrackets(Lcars.Butterscotch, Modifier.fillMaxSize())
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 30.dp).graphicsLayer { alpha = overlay },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("CH ${(s.index + 1).toString().padStart(2, '0')}  ·  $ext  ·  ITEM ${s.index + 1} OF ${s.queue.size}", style = lcarsStyle(14.sp, Lcars.Peach, FontWeight.Medium, 2.sp))
            Spacer(Modifier.weight(1f))
            Text(timecode(s.positionMs), style = lcarsStyle(18.sp, Lcars.Gold, FontWeight.SemiBold, 2.sp))
        }

        if (!s.isPlaying) {
            val pulse by rememberInfiniteTransition().animateFloat(1f, 1.08f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
            LcarsPill(
                "Play",
                Lcars.Gold,
                Modifier.align(Alignment.Center).graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                },
                height = 74.dp,
            ) { c.playback.toggle() }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .graphicsLayer {
                    alpha = overlay
                    translationY = (1f - overlay) * 26.dp.toPx()
                }
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE0000000))))
                .padding(start = 36.dp, end = 36.dp, top = 60.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(cur.title, style = lcarsStyle(28.sp, Lcars.Moonlight, FontWeight.SemiBold, 1.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            LcarsScrubBar(s.positionMs, s.durationMs, Lcars.Lilac) {
                c.playback.seekTo(it)
                activity++
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LcarsPill(if (s.isPlaying) "Pause" else "Play", Lcars.Gold, Modifier.width(110.dp), height = 40.dp, roundRight = false) { c.playback.toggle() }
                LcarsPill("−10 s", Lcars.Violet, height = 40.dp, roundLeft = false, roundRight = false) { c.playback.skip(-10_000) }
                LcarsPill("+10 s", Lcars.Violet, height = 40.dp, roundLeft = false) { c.playback.skip(10_000) }
                Spacer(Modifier.width(14.dp))
                Text(
                    "${formatDuration(s.positionMs, blankWhenZero = false)} / ${formatDuration(s.durationMs)}",
                    style = lcarsStyle(16.sp, Lcars.Lilac),
                )
                Spacer(Modifier.width(24.dp))
                Text("VOL ${s.volume}", style = lcarsStyle(13.sp, Lcars.Gray))
                Spacer(Modifier.width(6.dp))
                LcarsVolumeMeter(s.volume, { c.playback.setVolume(it) })
                Spacer(Modifier.width(14.dp))
                LcarsPill("Prev", Lcars.Bluey, height = 40.dp, roundRight = false) { c.playback.previous() }
                LcarsPill("Next", Lcars.Bluey, height = 40.dp, roundLeft = false) { c.playback.next() }
                Spacer(Modifier.width(14.dp))
                LcarsPill(if (fullscreen) "Exit full screen" else "Full screen", Lcars.Butterscotch, height = 40.dp, onClick = onToggleFullscreen)
            }
        }
    }
}

private fun timecode(ms: Long): String {
    val total = ms / 1000
    fun p(n: Long) = n.toString().padStart(2, '0')
    val frames = (ms % 1000) * 24 / 1000
    return "${p(total / 3600)}:${p(total % 3600 / 60)}:${p(total % 60)}:${p(frames)}"
}
