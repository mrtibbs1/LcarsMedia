package com.lcars.media.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.player.PlayerState
import com.lcars.media.ui.components.LcarsElbow
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsSideButton
import com.lcars.media.ui.screens.LibraryScreen
import com.lcars.media.ui.screens.NowPlayingScreen
import com.lcars.media.ui.screens.PlaylistsScreen
import com.lcars.media.ui.screens.TransferScreen
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.LcarsTheme
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.currentTimeMillis
import com.lcars.media.util.stardate
import kotlinx.coroutines.delay

enum class Screen(val label: String, val code: String, val color: Color) {
    LIBRARY("Library", "01-4710", Lcars.Ice),
    PLAYLISTS("Playlists", "02-1701", Lcars.Butterscotch),
    NOW_PLAYING("Now Playing", "03-2364", Lcars.Lilac),
    TRANSFER("Transfer", "04-7781", Lcars.Tangerine),
}

@Composable
fun App(c: AppController) {
    LcarsTheme {
        var screen by remember { mutableStateOf(Screen.LIBRARY) }
        val player by c.playback.state.collectAsState()
        val onPlayed: (MediaItem) -> Unit = { if (it.kind == MediaKind.VIDEO) screen = Screen.NOW_PLAYING }

        BoxWithConstraints(Modifier.fillMaxSize().background(Lcars.Black)) {
            val compact = maxWidth < 640.dp
            val sideW = if (compact) 84.dp else 150.dp
            val barH = if (compact) 18.dp else 26.dp
            val elbowH = if (compact) 56.dp else 76.dp
            val gap = if (compact) 3.dp else 5.dp

            Column(Modifier.fillMaxSize().padding(if (compact) 4.dp else 10.dp)) {
                // ── Header: elbow + title bar ─────────────────────────────
                Row(Modifier.fillMaxWidth().height(elbowH)) {
                    LcarsElbow(screen.color, sideW, barH, Modifier.width(sideW + if (compact) 28.dp else 70.dp).fillMaxHeight())
                    Spacer(Modifier.width(gap))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Box(Modifier.weight(1f).height(barH).background(Lcars.Bluey))
                            Spacer(Modifier.width(gap))
                            Text(
                                screen.label.uppercase(),
                                style = lcarsStyle(if (compact) 20.sp else 32.sp, screen.color, FontWeight.Bold, 2.sp),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            Spacer(Modifier.width(gap))
                            Box(Modifier.width(if (compact) 20.dp else 56.dp).height(barH).background(Lcars.Lilac))
                        }
                        Spacer(Modifier.weight(1f))
                        HeaderStatus(c, compact)
                    }
                }
                Spacer(Modifier.height(gap))

                // ── Body: sidebar + content ───────────────────────────────
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.width(sideW).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        Screen.entries.forEach { s ->
                            LcarsSideButton(
                                label = s.label,
                                code = s.code,
                                color = s.color,
                                selected = s == screen,
                                compact = compact,
                                modifier = Modifier.height(if (compact) 54.dp else 66.dp),
                            ) { screen = s }
                        }
                        Box(Modifier.fillMaxWidth().weight(1f).background(Lcars.Dim)) {
                            Text(
                                "LCARS\n${c.platform.platformName.uppercase()}",
                                style = lcarsStyle(10.sp, Lcars.Gray, FontWeight.Medium),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(if (compact) 22.dp else 36.dp).background(Lcars.Peach))
                    }
                    Spacer(Modifier.width(if (compact) 6.dp else 14.dp))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (screen) {
                            Screen.LIBRARY -> LibraryScreen(c, compact, onPlayed)
                            Screen.PLAYLISTS -> PlaylistsScreen(c, compact, onPlayed)
                            Screen.NOW_PLAYING -> NowPlayingScreen(c, compact)
                            Screen.TRANSFER -> TransferScreen(c, compact)
                        }
                    }
                }
                Spacer(Modifier.height(gap))

                // ── Footer: mirrored elbow + mini player ──────────────────
                Row(Modifier.fillMaxWidth().height(elbowH)) {
                    LcarsElbow(Lcars.Peach, sideW, barH, Modifier.width(sideW + if (compact) 28.dp else 70.dp).fillMaxHeight(), flip = true)
                    Spacer(Modifier.width(gap))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                        MiniPlayer(player, c, compact) { screen = Screen.NOW_PLAYING }
                        Spacer(Modifier.height(gap))
                        Row(Modifier.fillMaxWidth().height(barH)) {
                            Box(Modifier.weight(3f).fillMaxHeight().background(Lcars.Butterscotch))
                            Spacer(Modifier.width(gap))
                            Box(Modifier.weight(1f).fillMaxHeight().background(Lcars.Ice))
                            Spacer(Modifier.width(gap))
                            Box(Modifier.width(if (compact) 20.dp else 44.dp).fillMaxHeight().background(Lcars.Mars))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderStatus(c: AppController, compact: Boolean) {
    var now by remember { mutableStateOf(currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = currentTimeMillis()
        }
    }
    Text(
        if (compact) "SD ${stardate(now)}" else "${c.platform.deviceName.uppercase()}   ·   STARDATE ${stardate(now)}",
        style = lcarsStyle(if (compact) 10.sp else 12.sp, Lcars.Gray, FontWeight.Medium),
        maxLines = 1,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MiniPlayer(s: PlayerState, c: AppController, compact: Boolean, onOpen: () -> Unit) {
    val cur = s.current
    Row(Modifier.fillMaxWidth().height(if (compact) 28.dp else 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (cur == null) "AUDIO SUBSYSTEM STANDING BY"
            else "${if (s.isPlaying) "PLAYING" else "PAUSED"}  ·  ${cur.title.uppercase()}",
            style = lcarsStyle(if (compact) 11.sp else 14.sp, if (cur != null) Lcars.Gold else Lcars.Gray),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).clickable(onClick = onOpen),
        )
        if (cur != null) {
            LcarsPill(if (s.isPlaying) "Pause" else "Play", Lcars.Gold, height = if (compact) 26.dp else 30.dp, roundRight = false) {
                c.playback.toggle()
            }
            Spacer(Modifier.width(3.dp))
            LcarsPill("Next", Lcars.Bluey, height = if (compact) 26.dp else 30.dp, roundLeft = false) { c.playback.next() }
        }
    }
}
