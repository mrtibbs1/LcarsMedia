package com.lcars.media.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.player.PlayerState
import com.lcars.media.ui.components.LcarsElbow
import com.lcars.media.ui.components.LcarsIndicatorLights
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsSideButton
import com.lcars.media.ui.components.rememberPulse
import com.lcars.media.ui.screens.LibraryScreen
import com.lcars.media.ui.screens.NowPlayingScreen
import com.lcars.media.ui.screens.BuilderRequest
import com.lcars.media.ui.screens.PlaylistBuilder
import com.lcars.media.ui.screens.PlaylistsScreen
import com.lcars.media.ui.screens.RemoteScreen
import com.lcars.media.ui.screens.SettingsScreen
import com.lcars.media.ui.screens.TransferScreen
import com.lcars.media.ui.screens.VideoPlayer
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.LcarsPalettes
import com.lcars.media.ui.theme.LcarsTheme
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.currentTimeMillis
import com.lcars.media.util.stardate
import kotlinx.coroutines.delay

enum class Screen(val label: String, val code: String) {
    LIBRARY("Library", "01-4710"),
    PLAYLISTS("Playlists", "02-1701"),
    NOW_PLAYING("Now Playing", "03-2364"),
    TRANSFER("Transfer", "04-7781"),
    REMOTE("Remote", "05-1031"),
    SETTINGS("Settings", "06-0047");

    /** Read from the active palette, so a theme change recolours the sidebar and header. */
    val color: Color
        get() = when (this) {
            LIBRARY -> Lcars.Ice
            PLAYLISTS -> Lcars.Butterscotch
            NOW_PLAYING -> Lcars.Lilac
            TRANSFER -> Lcars.Tangerine
            REMOTE -> Lcars.Sky
            SETTINGS -> Lcars.Peach
        }
}

/** Progress (0..1) of one step of the startup sequence, eased. */
private fun step(boot: Float, start: Float, length: Float): Float =
    FastOutSlowInEasing.transform(((boot - start) / length).coerceIn(0f, 1f))

@Composable
fun App(c: AppController) {
    // Apply the saved LCARS theme before anything reads a colour.
    val deviceSettings by c.settings.collectAsState()
    Lcars.palette = LcarsPalettes.byId(deviceSettings.theme)
    LcarsTheme {
        var screen by remember { mutableStateOf(Screen.LIBRARY) }
        var fullscreen by remember { mutableStateOf(false) }
        var alertText by remember { mutableStateOf<String?>(null) }
        var builder by remember { mutableStateOf<BuilderRequest?>(null) }
        var selectAfterSave by remember { mutableStateOf<String?>(null) }
        val player by c.playback.state.collectAsState()
        val onPlayed: (MediaItem) -> Unit = { if (it.kind == MediaKind.VIDEO) screen = Screen.NOW_PLAYING }

        // Red alert: flashes the frame for a few seconds when something fails.
        LaunchedEffect(Unit) {
            c.alerts.collect {
                alertText = it
                delay(3_500)
                alertText = null
            }
        }

        // Startup sequence: elbows sweep out, bars extend, buttons drop in, title types in, content fades up.
        val boot = remember { Animatable(0f) }
        LaunchedEffect(Unit) { boot.animateTo(1f, tween(1700, easing = LinearEasing)) }
        val b = boot.value

        // Screen change: a coloured band sweeps across, then the new screen fades in.
        val wipe = remember { Animatable(1f) }
        LaunchedEffect(screen) {
            wipe.snapTo(0f)
            wipe.animateTo(1f, tween(550, easing = FastOutLinearInEasing))
        }
        val headerColor by animateColorAsState(screen.color, tween(600))
        val pulse = rememberPulse()

        val alertBlink = rememberInfiniteTransition().animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(keyframes {
                durationMillis = 500
                0f at 0
                0f at 249
                1f at 250
                1f at 499
            }),
        )
        val alerting = alertText != null
        fun frame(base: Color): Color =
            if (!alerting) base else if (alertBlink.value > 0.5f) Lcars.Mars else Color(0xFF4A0D0D)

        // Full-screen video: only while a video is loaded.
        val setFullscreen: (Boolean) -> Unit = { on ->
            fullscreen = on
            c.platform.setFullscreen(on)
        }
        LaunchedEffect(player.current?.kind) {
            if (fullscreen && player.current?.kind != MediaKind.VIDEO) setFullscreen(false)
        }
        if (fullscreen && player.current?.kind == MediaKind.VIDEO) {
            Box(Modifier.fillMaxSize().background(Lcars.Black)) {
                VideoPlayer(c, player, fullscreen = true, onToggleFullscreen = { setFullscreen(false) }, modifier = Modifier.fillMaxSize())
            }
            return@LcarsTheme
        }

        BoxWithConstraints(Modifier.fillMaxSize().background(Lcars.Black)) {
            val compact = maxWidth < 640.dp
            val sideW = if (compact) 84.dp else 150.dp
            val barH = if (compact) 18.dp else 26.dp
            val elbowH = if (compact) 56.dp else 76.dp
            val gap = if (compact) 3.dp else 5.dp
            val elbowExtra = if (compact) 28.dp else 70.dp

            val elbowIn = step(b, 0f, 0.42f)
            val barsIn = step(b, 0.26f, 0.36f)
            val titleIn = step(b, 0.58f, 0.4f)
            val bodyIn = step(b, 0.68f, 0.32f)

            Column(Modifier.fillMaxSize().padding(if (compact) 4.dp else 10.dp)) {
                // ── Header ───────────────────────────────────────────
                Row(Modifier.fillMaxWidth().height(elbowH)) {
                    LcarsElbow(
                        frame(headerColor), sideW, barH,
                        Modifier.width(sideW + elbowExtra).fillMaxHeight().graphicsLayer {
                            scaleX = 0.05f + 0.95f * elbowIn
                            scaleY = 0.3f + 0.7f * elbowIn
                            alpha = elbowIn
                            transformOrigin = TransformOrigin(0f, 0f)
                        },
                    )
                    Spacer(Modifier.width(gap))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Box(Modifier.weight(1f).height(barH).barIn(barsIn).drawBehind { drawRect(frame(lerp(Lcars.Bluey, Color.White, 0.22f * pulse.value))) })
                            Spacer(Modifier.width(gap))
                            Text(
                                screen.label.uppercase(),
                                style = lcarsStyle(if (compact) 22.sp else 36.sp, headerColor, FontWeight.Bold, 2.sp),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 4.dp).drawWithContent {
                                    val shown = (titleIn * 10).toInt() / 10f // typed in, character-block style
                                    val content = this
                                    clipRect(right = size.width * shown) { content.drawContent() }
                                },
                            )
                            Spacer(Modifier.width(gap))
                            Box(Modifier.width(if (compact) 20.dp else 56.dp).height(barH).barIn(barsIn).background(frame(Lcars.Lilac)))
                        }
                        Spacer(Modifier.weight(1f))
                        HeaderStatus(c, compact, Modifier.graphicsLayer { alpha = bodyIn })
                    }
                }
                Spacer(Modifier.height(gap))

                // ── Body: sidebar + content ─────────────────────────
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.width(sideW).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        Screen.entries.forEachIndexed { i, s ->
                            val dropIn = step(b, 0.35f + i * 0.07f, 0.2f)
                            LcarsSideButton(
                                label = s.label,
                                code = s.code,
                                color = s.color,
                                selected = s == screen,
                                compact = compact,
                                modifier = Modifier.height(if (compact) 50.dp else 62.dp).graphicsLayer {
                                    alpha = dropIn
                                    translationY = (1f - dropIn) * -16.dp.toPx()
                                },
                            ) { screen = s }
                        }
                        Box(Modifier.fillMaxWidth().weight(1f).background(Lcars.Panel).graphicsLayer { alpha = bodyIn }) {
                            LcarsIndicatorLights(Modifier.fillMaxSize(), columns = if (compact) 3 else 4)
                            Text(
                                "LCARS\n${c.platform.platformName.uppercase()}",
                                style = lcarsStyle(10.sp, Lcars.Gray, FontWeight.Medium),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(if (compact) 22.dp else 36.dp).barIn(barsIn).background(frame(Lcars.Peach)))
                    }
                    Spacer(Modifier.width(if (compact) 6.dp else 14.dp))
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clipToBounds()
                            .graphicsLayer { alpha = bodyIn }
                            .drawWithContent {
                                drawContent()
                                val t = wipe.value
                                if (t < 1f) {
                                    val w = size.width * 0.4f
                                    val x = -1.1f * w + 3.7f * w * t
                                    drawRect(screen.color.copy(alpha = 0.9f * (1f - t)), Offset(x, 0f), Size(w, size.height))
                                }
                            },
                    ) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((wipe.value - 0.45f) / 0.55f).coerceIn(0f, 1f) }) {
                            when (screen) {
                                Screen.LIBRARY -> LibraryScreen(c, compact, onPlayed)
                                Screen.PLAYLISTS -> PlaylistsScreen(c, compact, onPlayed, onOpenBuilder = { builder = it }, selectRequest = selectAfterSave)
                                Screen.NOW_PLAYING -> NowPlayingScreen(c, compact) { setFullscreen(true) }
                                Screen.TRANSFER -> TransferScreen(c, compact)
                                Screen.REMOTE -> RemoteScreen(c, compact)
                                Screen.SETTINGS -> SettingsScreen(c, compact)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(gap))

                // ── Footer ───────────────────────────────────────────
                Row(Modifier.fillMaxWidth().height(elbowH)) {
                    LcarsElbow(
                        frame(Lcars.Peach), sideW, barH,
                        Modifier.width(sideW + elbowExtra).fillMaxHeight().graphicsLayer {
                            scaleX = 0.05f + 0.95f * elbowIn
                            scaleY = 0.3f + 0.7f * elbowIn
                            alpha = elbowIn
                            transformOrigin = TransformOrigin(0f, 1f)
                        },
                        flip = true,
                    )
                    Spacer(Modifier.width(gap))
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                        MiniPlayer(player, c, compact, Modifier.graphicsLayer { alpha = bodyIn }) { screen = Screen.NOW_PLAYING }
                        Spacer(Modifier.height(gap))
                        Row(Modifier.fillMaxWidth().height(barH)) {
                            Box(Modifier.weight(3f).fillMaxHeight().barIn(barsIn).background(frame(Lcars.Butterscotch)))
                            Spacer(Modifier.width(gap))
                            Box(Modifier.weight(1f).fillMaxHeight().barIn(barsIn).drawBehind { drawRect(frame(lerp(Lcars.Ice, Color.White, 0.22f * (1f - pulse.value)))) })
                            Spacer(Modifier.width(gap))
                            Box(Modifier.width(if (compact) 20.dp else 44.dp).fillMaxHeight().barIn(barsIn).background(frame(Lcars.Mars)))
                        }
                    }
                }
            }

            // Drag-and-drop playlist builder window, over the whole frame.
            builder?.let { request ->
                PlaylistBuilder(c, request, compact) { savedId ->
                    builder = null
                    if (savedId != null) {
                        selectAfterSave = savedId
                        screen = Screen.PLAYLISTS
                    }
                }
            }

            alertText?.let { AlertBanner(it, alertBlink.value > 0.5f, compact, Modifier.align(Alignment.Center)) }
        }
    }
}

/** Bars grow out from the left during startup. */
private fun Modifier.barIn(progress: Float): Modifier = this.graphicsLayer {
    scaleX = progress
    transformOrigin = TransformOrigin(0f, 0.5f)
}

@Composable
private fun AlertBanner(text: String, bright: Boolean, compact: Boolean, modifier: Modifier) {
    val h = if (compact) 48.dp else 70.dp
    Row(
        modifier.graphicsLayer { alpha = if (bright) 1f else 0.3f },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(if (compact) 30.dp else 60.dp).height(h).background(Lcars.Mars, RoundedCornerShape(topStart = h / 2, bottomStart = h / 2, topEnd = 3.dp, bottomEnd = 3.dp)))
        Box(
            Modifier.height(h).background(Lcars.Black).border(3.dp, Lcars.Mars).padding(horizontal = if (compact) 14.dp else 34.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("ALERT · ${text.uppercase()}", style = lcarsStyle(if (compact) 22.sp else 42.sp, Lcars.Mars, FontWeight.Bold, 4.sp), maxLines = 1)
        }
        Box(Modifier.width(if (compact) 30.dp else 60.dp).height(h).background(Lcars.Mars, RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = h / 2, bottomEnd = h / 2)))
    }
}

@Composable
private fun HeaderStatus(c: AppController, compact: Boolean, modifier: Modifier) {
    var now by remember { mutableStateOf(currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = currentTimeMillis()
        }
    }
    Text(
        if (compact) "SD ${stardate(now)}" else "${c.platform.deviceName.uppercase()}   ·   STARDATE ${stardate(now)}",
        style = lcarsStyle(if (compact) 10.sp else 13.sp, Lcars.Gray, FontWeight.Medium),
        maxLines = 1,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun MiniPlayer(s: PlayerState, c: AppController, compact: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    val cur = s.current
    Row(modifier.fillMaxWidth().height(if (compact) 28.dp else 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (cur == null) "AUDIO SUBSYSTEM STANDING BY"
            else "${if (s.isPlaying) "PLAYING" else "PAUSED"}  ·  ${cur.title.uppercase()}",
            style = lcarsStyle(if (compact) 12.sp else 16.sp, if (cur != null) Lcars.Gold else Lcars.Gray),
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
