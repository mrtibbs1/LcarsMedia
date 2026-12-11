package com.lcars.media.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.ui.components.LcarsPanel
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.components.enterSlide
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.LcarsPalette
import com.lcars.media.ui.theme.LcarsPalettes
import com.lcars.media.ui.theme.lcarsStyle

/** Theme picker and device switches. */
@Composable
fun SettingsScreen(c: AppController, compact: Boolean) {
    val settings by c.settings.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LcarsPanel("Display theme", Lcars.Peach, Modifier.fillMaxWidth()) {
            SmallText("CHOOSE AN LCARS ERA. THE WHOLE INTERFACE CHANGES AT ONCE AND IS REMEMBERED ON THIS DEVICE.")
            Spacer(Modifier.height(8.dp))
            val rows = if (compact) LcarsPalettes.all.map { listOf(it) } else LcarsPalettes.all.chunked(2)
            rows.forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { i, palette ->
                        ThemeCard(
                            palette = palette,
                            active = palette.id == settings.theme,
                            modifier = Modifier.weight(1f).enterSlide(r * 2 + i),
                        ) { c.updateSettings { it.copy(theme = palette.id) } }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        LcarsPanel("This device", Lcars.Ice, Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LcarsPill(
                    if (settings.allowRemoteControl) "Remote control: allowed" else "Remote control: blocked",
                    if (settings.allowRemoteControl) Lcars.Ice else Lcars.Mars,
                    height = 34.dp,
                ) { c.updateSettings { it.copy(allowRemoteControl = !it.allowRemoteControl) } }
                LcarsPill(
                    if (settings.autoSync) "Auto-sync: on" else "Auto-sync: paused",
                    Lcars.Sky,
                    selected = settings.autoSync,
                    height = 34.dp,
                ) { c.updateSettings { it.copy(autoSync = !it.autoSync) } }
            }
            Spacer(Modifier.height(8.dp))
            SmallText("LCARS MEDIA ${c.platform.appVersion}  ·  ${c.platform.deviceName.uppercase()}  ·  ${c.platform.platformName.uppercase()}")
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** A theme drawn in its own colours: a mini elbow, a row of swatches and its name. */
@Composable
private fun ThemeCard(palette: LcarsPalette, active: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    Row(
        modifier
            .height(118.dp)
            .clip(shape)
            .background(palette.panel)
            .border(if (active) 3.dp else 1.dp, if (active) palette.gold else palette.panelEdge, shape)
            .clickable(onClick = onPick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniElbow(palette, Modifier.width(78.dp).fillMaxHeight())
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(palette.name.uppercase(), style = lcarsStyle(22.sp, palette.moonlight, FontWeight.Bold, 2.sp), maxLines = 1)
            Text(palette.era.uppercase(), style = lcarsStyle(11.sp, palette.gray, FontWeight.Medium, 1.sp), maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(palette.tangerine, palette.butterscotch, palette.peach, palette.gold, palette.lilac, palette.ice, palette.bluey, palette.mars)
                    .forEach { Box(Modifier.width(18.dp).height(12.dp).clip(RoundedCornerShape(3.dp)).background(it)) }
            }
            Text(
                if (active) "ACTIVE" else "TAP TO APPLY",
                style = lcarsStyle(12.sp, if (active) palette.gold else palette.sky, FontWeight.SemiBold, 2.sp),
            )
        }
    }
}

@Composable
private fun MiniElbow(p: LcarsPalette, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.45f
        val bh = h * 0.16f
        val outer = sw * 0.9f
        val inner = bh * 0.9f
        val path = Path().apply {
            moveTo(0f, h * 0.55f)
            lineTo(0f, outer)
            arcTo(Rect(0f, 0f, outer * 2, outer * 2), 180f, 90f, false)
            lineTo(w, 0f)
            lineTo(w, bh)
            lineTo(sw + inner, bh)
            arcTo(Rect(sw, bh, sw + inner * 2, bh + inner * 2), 270f, -90f, false)
            lineTo(sw, h * 0.55f)
            close()
        }
        drawPath(path, p.tangerine)
        val gap = h * 0.04f
        val blocks = listOf(p.lilac, p.ice, p.gold)
        val bhBlock = (h * 0.45f - gap * blocks.size) / blocks.size
        blocks.forEachIndexed { i, color ->
            drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(0f, h * 0.55f + gap + i * (bhBlock + gap)), size = androidx.compose.ui.geometry.Size(sw, bhBlock))
        }
    }
}
