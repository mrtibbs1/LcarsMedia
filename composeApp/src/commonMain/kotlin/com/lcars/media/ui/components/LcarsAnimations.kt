package com.lcars.media.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.lcarsStyle
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val TAU = (2 * PI).toFloat()

/** Seconds since first composition, advancing every frame while [running]; freezes when paused. */
@Composable
fun rememberAnimTime(running: Boolean = true): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                time.floatValue += (now - last) / 1_000_000_000f
                last = now
            }
        }
    }
    return time
}

/** Like [rememberAnimTime] but ticks a few times a second: for slow ambient effects that need no 60 fps. */
@Composable
fun rememberSteppedTime(stepMs: Long = 80): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(stepMs)
            time.floatValue += stepMs / 1000f
        }
    }
    return time
}

/** 0→1→0 breathing value, for gently pulsing bars. */
@Composable
fun rememberPulse(periodMs: Int = 3000): State<Float> {
    val transition = rememberInfiniteTransition()
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs / 2), RepeatMode.Reverse))
}

/** List rows slide in from the left one after another when a screen opens. */
@Composable
fun Modifier.enterSlide(index: Int): Modifier {
    val anim = remember { Animatable(if (index < 12) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (anim.value < 1f) {
            delay(index * 55L)
            anim.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
    }
    return this.graphicsLayer {
        alpha = anim.value
        translationX = (1f - anim.value) * -28.dp.toPx()
    }
}

/** Blinking indicator lights for the sidebar, Picard-era style. */
@Composable
fun LcarsIndicatorLights(modifier: Modifier = Modifier, columns: Int = 4) {
    val time by rememberSteppedTime()
    val palette = listOf(Lcars.Ice, Lcars.Butterscotch, Lcars.Lilac, Lcars.Gold, Lcars.Bluey, Lcars.Mars)
    val periods = floatArrayOf(2.4f, 1.3f, 3.1f, 0.9f, 1.7f)
    Canvas(modifier) {
        val pad = 10.dp.toPx()
        val gap = 6.dp.toPx()
        val h = 10.dp.toPx()
        val w = (size.width - pad * 2 - gap * (columns - 1)) / columns
        if (w <= 0f) return@Canvas
        val rows = ((size.height - pad * 2 + gap) / (h + gap)).toInt().coerceIn(0, 14)
        for (r in 0 until rows) {
            for (col in 0 until columns) {
                val i = r * columns + col
                val level = 0.2f + 0.8f * (0.5f + 0.5f * sin(time * TAU / periods[i % 5] + i * 1.7f))
                drawRoundRect(
                    color = palette[(i * 7) % 6].copy(alpha = level),
                    topLeft = Offset(pad + col * (w + gap), pad + r * (h + gap)),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
        }
    }
}

/**
 * Circular audio visualizer: a slowly rotating ring of level bars, a sensor sweep and a core that
 * pulses with the beat. Everything freezes when [active] is false (paused).
 */
@Composable
fun LcarsRadialVisualizer(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val time by rememberAnimTime(active)
    val periods = remember { floatArrayOf(0.9f, 0.6f, 1.2f, 0.75f) }
    Canvas(modifier) {
        val t = time
        val r = size.minDimension / 2
        val c = center
        rotate(degrees = t * 138f, pivot = c) {
            drawCircle(
                brush = Brush.sweepGradient(
                    0f to Color.Transparent,
                    0.19f to color.copy(alpha = 0.6f),
                    0.195f to Color.Transparent,
                    1f to Color.Transparent,
                    center = c,
                ),
                radius = r * 0.66f,
                center = c,
            )
        }
        val stroke = (r * 0.028f).coerceAtLeast(2f)
        for (i in 0 until 48) {
            val level = if (active) {
                (0.55f + 0.45f * sin(t * TAU / periods[i % 4] + i * 0.9f)).coerceIn(0.1f, 1f)
            } else 0.08f
            val a = (i * 7.5f + t * 9f) * PI.toFloat() / 180f
            val inner = r * 0.70f
            val outer = inner + r * 0.28f * level
            val dir = Offset(cos(a), sin(a))
            drawLine(
                color = if (i % 8 == 0) Lcars.Gold else if (i % 2 == 0) Lcars.Ice else color,
                start = c + dir * inner,
                end = c + dir * outer,
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(color, radius = r * 0.6f, center = c, style = Stroke(2.dp.toPx()))
        drawCircle(Lcars.Bluey, radius = r * 0.43f, center = c, style = Stroke(1.dp.toPx()))
        val beat = if (active) 0.5f + 0.5f * sin(t * TAU / 0.96f) else 0f
        val core = r * 0.24f * (1f + 0.1f * beat)
        drawCircle(
            brush = Brush.radialGradient(listOf(Lcars.Gold.copy(alpha = 0.45f), Color.Transparent), center = c, radius = core * 1.8f),
            radius = core * 1.8f,
            center = c,
        )
        drawCircle(Lcars.Gold, radius = core, center = c)
    }
}

/** Waveform-style seek bar: tap or drag anywhere to jump. Played part lights up; glowing playhead. */
@Composable
fun LcarsWaveformSeek(
    positionMs: Long,
    durationMs: Long,
    color: Color,
    modifier: Modifier = Modifier,
    bars: Int = 120,
    onSeek: (Long) -> Unit,
) {
    val seek by rememberUpdatedState(onSeek)
    var drag by remember { mutableStateOf<Float?>(null) }
    val heights = remember(bars) {
        FloatArray(bars) { i -> (0.14f + 0.8f * abs(sin(i * 0.37f) * cos(i * 0.113f)) + ((i * 7) % 4) * 0.015f).coerceIn(0.1f, 1f) }
    }
    val enabled = durationMs > 0
    val fraction = drag ?: if (enabled) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier.fillMaxWidth().height(64.dp)
            .pointerInput(durationMs) {
                if (!enabled) return@pointerInput
                detectTapGestures { seek(((it.x / size.width).coerceIn(0f, 1f) * durationMs).toLong()) }
            }
            .pointerInput(durationMs) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        drag?.let { seek((it * durationMs).toLong()) }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val h = size.height * 0.86f * heights[i]
            val played = (i + 0.5f) / bars <= fraction
            drawRoundRect(
                color = if (played) color else Lcars.Dim,
                topLeft = Offset(i * (w + gap), (size.height - h) / 2),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2),
            )
        }
        if (enabled) {
            val x = fraction * size.width
            drawLine(Lcars.Gold.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 12.dp.toPx())
            drawLine(Lcars.Gold, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
        }
    }
}

/** Slim seek bar for video, with a glowing handle. */
@Composable
fun LcarsScrubBar(positionMs: Long, durationMs: Long, color: Color, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    val seek by rememberUpdatedState(onSeek)
    var drag by remember { mutableStateOf<Float?>(null) }
    val enabled = durationMs > 0
    val fraction = drag ?: if (enabled) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier.fillMaxWidth().height(26.dp)
            .pointerInput(durationMs) {
                if (!enabled) return@pointerInput
                detectTapGestures { seek(((it.x / size.width).coerceIn(0f, 1f) * durationMs).toLong()) }
            }
            .pointerInput(durationMs) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        drag?.let { seek((it * durationMs).toLong()) }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val track = 6.dp.toPx()
        val y = size.height / 2
        drawRoundRect(Lcars.Dim, Offset(0f, y - track / 2), Size(size.width, track), CornerRadius(track / 2))
        drawRoundRect(color, Offset(0f, y - track / 2), Size(size.width * fraction, track), CornerRadius(track / 2))
        for (q in 1..3) {
            val x = size.width * q / 4f
            drawLine(Color.Black, Offset(x, y - track), Offset(x, y + track), strokeWidth = 2.dp.toPx())
        }
        val x = size.width * fraction
        drawCircle(Lcars.Gold.copy(alpha = 0.3f), radius = 16.dp.toPx(), center = Offset(x, y))
        drawCircle(Lcars.Gold, radius = 9.dp.toPx(), center = Offset(x, y))
    }
}

/** Stepped volume meter; tap or drag to set 0–100. */
@Composable
fun LcarsVolumeMeter(volume: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val change by rememberUpdatedState(onChange)
    fun pct(x: Float, width: Int) = ((x / width).coerceIn(0f, 1f) * 20).roundToInt() * 5
    Canvas(
        modifier.width(150.dp).height(24.dp)
            .pointerInput(Unit) { detectTapGestures { change(pct(it.x, size.width)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> change(pct(c.position.x, size.width)) } },
    ) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * 19) / 20
        for (i in 0 until 20) {
            val h = size.height * (0.3f + i * 0.035f)
            val lit = i < volume / 5
            drawRoundRect(
                color = if (!lit) Lcars.Dim else if (i >= 16) Lcars.Butterscotch else Lcars.Ice,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(1.5f),
            )
        }
    }
}

/** LCARS corner brackets framing the video picture. */
@Composable
fun LcarsCornerBrackets(color: Color, modifier: Modifier = Modifier, inset: Dp = 16.dp, length: Dp = 64.dp) {
    Canvas(modifier) {
        val s = inset.toPx()
        val len = length.toPx()
        val r = len * 0.3f
        val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
        fun bracket(ox: Float, oy: Float, sx: Float, sy: Float) {
            val p = Path().apply {
                moveTo(ox, oy + sy * len)
                lineTo(ox, oy + sy * r)
                quadraticTo(ox, oy, ox + sx * r, oy)
                lineTo(ox + sx * len, oy)
            }
            drawPath(p, color, style = stroke)
        }
        bracket(s, s, 1f, 1f)
        bracket(size.width - s, s, -1f, 1f)
        bracket(s, size.height - s, 1f, -1f)
        bracket(size.width - s, size.height - s, -1f, -1f)
    }
}

/** Two devices joined by a data channel; chevrons stream across while a transfer runs. */
@Composable
fun LcarsTransferChannel(
    leftName: String,
    rightName: String,
    active: Boolean,
    reverse: Boolean,
    modifier: Modifier = Modifier,
) {
    val time by rememberAnimTime(active)
    Row(modifier.fillMaxWidth().height(96.dp), verticalAlignment = Alignment.CenterVertically) {
        DeviceBlock(leftName, "This device", Lcars.Tangerine, left = true)
        Box(Modifier.weight(1f).height(52.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val line = 2.dp.toPx()
                drawRect(Lcars.PanelEdge, Offset.Zero, Size(size.width, line))
                drawRect(Lcars.PanelEdge, Offset(0f, size.height - line), Size(size.width, line))
                if (!active) return@Canvas
                val cw = 20.dp.toPx()
                val ch = 26.dp.toPx()
                scale(scaleX = if (reverse) -1f else 1f, scaleY = 1f, pivot = center) {
                    for (k in 0 until 6) {
                        val f = ((time / 1.4f) + k / 6f) % 1f
                        val x = -cw + f * (size.width + cw)
                        val fade = (minOf(f, 1f - f) * 5f).coerceIn(0f, 1f)
                        val y = (size.height - ch) / 2
                        val p = Path().apply {
                            moveTo(x, y)
                            lineTo(x + cw * 0.45f, y)
                            lineTo(x + cw, y + ch / 2)
                            lineTo(x + cw * 0.45f, y + ch)
                            lineTo(x, y + ch)
                            lineTo(x + cw * 0.55f, y + ch / 2)
                            close()
                        }
                        drawPath(p, Lcars.Gold.copy(alpha = fade))
                    }
                }
            }
            if (!active) {
                Text("CHANNEL IDLE", style = lcarsStyle(14.sp, Lcars.Gray.copy(alpha = 0.6f), FontWeight.SemiBold, 4.sp))
            }
        }
        DeviceBlock(rightName, "Linked device", Lcars.Lilac, left = false)
    }
}

@Composable
private fun DeviceBlock(name: String, caption: String, color: Color, left: Boolean) {
    val shape = if (left) {
        RoundedCornerShape(topStart = 30.dp, bottomStart = 30.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 30.dp, bottomEnd = 30.dp)
    }
    Box(
        Modifier.width(150.dp).fillMaxHeight().clip(shape).background(Lcars.Panel).border(2.dp, color, shape)
            .padding(horizontal = 18.dp),
        contentAlignment = if (left) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Column(horizontalAlignment = if (left) Alignment.Start else Alignment.End) {
            Text(name.uppercase(), style = lcarsStyle(20.sp, color), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(caption.uppercase(), style = lcarsStyle(11.sp, Lcars.Gray, FontWeight.Medium))
        }
    }
}
