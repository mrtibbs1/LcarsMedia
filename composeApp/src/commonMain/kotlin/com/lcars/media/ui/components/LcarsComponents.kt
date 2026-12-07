package com.lcars.media.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.formatDuration
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The signature LCARS "elbow": a sidebar that sweeps into a horizontal bar. */
@Composable
fun LcarsElbow(
    color: Color,
    sidebarWidth: Dp,
    barHeight: Dp,
    modifier: Modifier = Modifier,
    flip: Boolean = false,
) {
    Canvas(modifier.then(if (flip) Modifier.graphicsLayer(scaleY = -1f) else Modifier)) {
        val w = size.width
        val h = size.height
        val sw = sidebarWidth.toPx().coerceAtMost(w)
        val bh = barHeight.toPx().coerceAtMost(h)
        val outer = minOf(sw * 0.85f, h)
        val inner = (minOf(bh, h - bh) * 0.9f).coerceAtLeast(0f)
        val path = Path().apply {
            moveTo(0f, h)
            lineTo(0f, outer)
            arcTo(Rect(0f, 0f, outer * 2, outer * 2), 180f, 90f, false)
            lineTo(w, 0f)
            lineTo(w, bh)
            lineTo(sw + inner, bh)
            arcTo(Rect(sw, bh, sw + inner * 2, bh + inner * 2), 270f, -90f, false)
            lineTo(sw, h)
            close()
        }
        drawPath(path, color)
    }
}

/** Rounded LCARS button. Ends can be squared off to build segmented button rows. */
@Composable
fun LcarsPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    height: Dp = 38.dp,
    roundLeft: Boolean = true,
    roundRight: Boolean = true,
    onClick: () -> Unit,
) {
    val r = height / 2
    val square = 3.dp
    val shape = RoundedCornerShape(
        topStart = if (roundLeft) r else square,
        bottomStart = if (roundLeft) r else square,
        topEnd = if (roundRight) r else square,
        bottomEnd = if (roundRight) r else square,
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        !enabled -> Lcars.Dim
        pressed -> Color.White
        selected -> Lcars.Moonlight
        else -> color
    }
    val bg by animateColorAsState(target, tween(if (pressed) 40 else 260))
    Box(
        modifier
            .height(height)
            .defaultMinSize(minWidth = height * 1.4f)
            .clip(shape)
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            style = lcarsStyle(if (height < 32.dp) 12.sp else 14.sp, if (enabled) Lcars.Black else Lcars.Gray),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Rectangular sidebar navigation block with a small reference code, LCARS style. */
@Composable
fun LcarsSideButton(
    label: String,
    code: String,
    color: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        when {
            pressed -> Color.White
            selected -> Lcars.Moonlight
            else -> color
        },
        tween(if (pressed) 40 else 300),
    )
    Box(
        modifier
            .fillMaxWidth()
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 6.dp, end = 8.dp, top = 3.dp, bottom = 4.dp),
    ) {
        Text(code, style = lcarsStyle(9.sp, Lcars.Black.copy(alpha = 0.55f), FontWeight.Medium), modifier = Modifier.align(Alignment.TopStart))
        Text(
            label.uppercase(),
            style = lcarsStyle(if (compact) 12.sp else 16.sp, Lcars.Black),
            textAlign = TextAlign.End,
            maxLines = 2,
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** A framed content panel with a coloured title cap. */
@Composable
fun LcarsPanel(
    title: String?,
    accent: Color,
    modifier: Modifier = Modifier,
    fillContent: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    Column(modifier.clip(shape).background(Lcars.Panel).border(1.dp, accent.copy(alpha = 0.45f), shape)) {
        if (title != null) {
            Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(26.dp).fillMaxHeight().background(accent))
                Text(
                    title.uppercase(),
                    style = lcarsStyle(15.sp, accent),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp).weight(1f, fill = false),
                )
                Box(Modifier.weight(1f).height(5.dp).background(accent.copy(alpha = 0.3f)))
                Spacer(Modifier.width(6.dp))
                actions()
                Spacer(Modifier.width(6.dp))
            }
        }
        Column(
            Modifier.fillMaxWidth().then(if (fillContent) Modifier.weight(1f) else Modifier).padding(10.dp),
            content = content,
        )
    }
}

/** Segmented progress bar. */
@Composable
fun LcarsProgress(fraction: Float, color: Color, modifier: Modifier = Modifier, segments: Int = 36) {
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val gap = 3.dp.toPx()
        val segW = (size.width - gap * (segments - 1)) / segments
        val lit = fraction.coerceIn(0f, 1f) * segments
        for (i in 0 until segments) {
            drawRoundRect(
                color = if (i < lit) color else Lcars.Dim,
                topLeft = Offset(i * (segW + gap), 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(2f),
            )
        }
    }
}

@Composable
fun LcarsSeekBar(positionMs: Long, durationMs: Long, color: Color, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = dragging ?: fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * durationMs).toLong()) }
                dragging = null
            },
            enabled = durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = Lcars.Gold,
                activeTrackColor = color,
                inactiveTrackColor = Lcars.Dim,
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            val shown = dragging?.let { (it * durationMs).toLong() } ?: positionMs
            Text(formatDuration(shown, blankWhenZero = false), style = lcarsStyle(13.sp, color))
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs), style = lcarsStyle(13.sp, Lcars.Gray))
        }
    }
}

@Composable
fun LcarsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onDone: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(19.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = lcarsStyle(15.sp, Lcars.Moonlight, FontWeight.Medium, 0.5.sp),
        cursorBrush = SolidColor(Lcars.Gold),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(Lcars.Panel)
            .border(1.dp, Lcars.Bluey, shape)
            .padding(horizontal = 16.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(placeholder.uppercase(), style = lcarsStyle(13.sp, Lcars.Gray, FontWeight.Medium), maxLines = 1)
                }
                inner()
            }
        },
    )
}

@Composable
fun LcarsDialog(
    title: String,
    accent: Color = Lcars.Tangerine,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.background(Lcars.Black).padding(4.dp)) {
            LcarsPanel(title, accent, Modifier.widthIn(min = 280.dp, max = 540.dp).heightIn(max = 620.dp)) {
                content()
            }
        }
    }
}

/** Large centred notice for empty states. */
@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier, color: Color = Lcars.Gray) {
    Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text.uppercase(), style = lcarsStyle(16.sp, color), textAlign = TextAlign.Center)
    }
}

@Composable
fun InfoLine(label: String, value: String, valueColor: Color = Lcars.Moonlight) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label.uppercase(), style = lcarsStyle(12.sp, Lcars.Gray), modifier = Modifier.width(120.dp))
        Text(value, style = lcarsStyle(13.sp, valueColor, FontWeight.SemiBold, 0.6.sp))
    }
}

/** Animated level bars shown while audio plays. */
@Composable
fun LcarsSpectrum(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition()
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
    )
    Canvas(modifier) {
        val bars = 32
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val level = if (active) {
                (0.4f + 0.3f * sin(phase * 2 + i * 0.55f) + 0.25f * sin(phase * 3 + i * 1.3f)).coerceIn(0.08f, 1f)
            } else 0.05f
            val h = size.height * level
            drawRoundRect(
                color = if (i % 7 == 0) Lcars.Gold else color,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2),
            )
        }
    }
}

/** Scrolling columns of numbers, a staple of Picard-era LCARS screens. */
@Composable
fun LcarsDataCascade(modifier: Modifier = Modifier, accent: Color = Lcars.Ice, rows: Int = 14) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(700)
            tick++
        }
    }
    Column(modifier, verticalArrangement = Arrangement.SpaceEvenly) {
        repeat(rows) { r ->
            val rnd = Random(tick * 31 + r)
            val line = buildString {
                repeat(3) {
                    append(rnd.nextInt(10, 9999).toString().padStart(4, '0'))
                    append("  ")
                }
            }
            Text(
                line,
                style = lcarsStyle(11.sp, if ((r + tick) % 5 == 0) accent else Lcars.Gray, FontWeight.Medium, 1.sp),
                maxLines = 1,
            )
        }
    }
}

/** Fills a box with a single colour; used for LCARS bar segments. */
@Composable
fun LcarsBlock(color: Color, modifier: Modifier) {
    Box(modifier.background(color))
}

@Composable
fun SectionLabel(text: String, color: Color = Lcars.Ice) {
    Text(text.uppercase(), style = lcarsStyle(13.sp, color), modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
}

@Composable
fun SmallText(text: String, color: Color = Lcars.Gray, modifier: Modifier = Modifier) {
    Text(text, style = lcarsStyle(12.sp, color, FontWeight.Medium, 0.5.sp), modifier = modifier)
}
