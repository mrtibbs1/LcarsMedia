package com.lcars.media.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.lcars.media.model.MediaKind
import com.lcars.media.resources.Res
import com.lcars.media.resources.antonio_bold
import com.lcars.media.resources.antonio_regular
import com.lcars.media.resources.antonio_semibold
import org.jetbrains.compose.resources.Font

/** Picard-era (2399) LCARS palette: cooler blues and lilacs with warm orange accents on deep navy. */
object Lcars {
    val Black = Color(0xFF000000)
    val Panel = Color(0xFF0A0F1E)
    val PanelEdge = Color(0xFF26324F)
    val Ice = Color(0xFF99CCFF)
    val Sky = Color(0xFFAABBFF)
    val Bluey = Color(0xFF5B78E6)
    val Lilac = Color(0xFFCC99FF)
    val Violet = Color(0xFF9977CC)
    val Peach = Color(0xFFFFBB99)
    val Butterscotch = Color(0xFFFF9966)
    val Tangerine = Color(0xFFFF8833)
    val Gold = Color(0xFFFFAA00)
    val Mars = Color(0xFFEE4444)
    val Gray = Color(0xFF7A7F9A)
    val Moonlight = Color(0xFFE4E8F2)
    val Dim = Color(0xFF2E3348)
}

/** Antonio: the tall, condensed LCARS face. Set by [LcarsTheme]; system sans-serif until then. */
var LcarsFont: FontFamily = FontFamily.SansSerif
    private set

fun lcarsStyle(
    size: TextUnit,
    color: Color = Lcars.Moonlight,
    weight: FontWeight = FontWeight.Bold,
    spacing: TextUnit = 1.6.sp,
) = TextStyle(
    fontFamily = LcarsFont,
    fontSize = size,
    color = color,
    fontWeight = weight,
    letterSpacing = spacing,
)

fun kindColor(kind: MediaKind): Color = when (kind) {
    MediaKind.MUSIC -> Lcars.Ice
    MediaKind.PODCAST -> Lcars.Butterscotch
    MediaKind.AUDIOBOOK -> Lcars.Lilac
    MediaKind.VIDEO -> Lcars.Gold
}

@Composable
fun LcarsTheme(content: @Composable () -> Unit) {
    LcarsFont = FontFamily(
        Font(Res.font.antonio_regular, FontWeight.Normal),
        Font(Res.font.antonio_semibold, FontWeight.SemiBold),
        Font(Res.font.antonio_bold, FontWeight.Bold),
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lcars.Tangerine,
            onPrimary = Lcars.Black,
            secondary = Lcars.Ice,
            onSecondary = Lcars.Black,
            background = Lcars.Black,
            onBackground = Lcars.Moonlight,
            surface = Lcars.Panel,
            onSurface = Lcars.Moonlight,
        ),
        content = content,
    )
}
