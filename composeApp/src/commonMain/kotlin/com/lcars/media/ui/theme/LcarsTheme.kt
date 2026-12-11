package com.lcars.media.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

/** One LCARS colour scheme. Every screen reads its colours through [Lcars], so switching palettes restyles the app. */
data class LcarsPalette(
    val id: String,
    val name: String,
    val era: String,
    val panel: Color,
    val panelEdge: Color,
    val ice: Color,
    val sky: Color,
    val bluey: Color,
    val lilac: Color,
    val violet: Color,
    val peach: Color,
    val butterscotch: Color,
    val tangerine: Color,
    val gold: Color,
    val mars: Color,
    val gray: Color,
    val moonlight: Color,
    val dim: Color,
)

object LcarsPalettes {
    /** Picard era (2399): cooler blues and lilacs with warm orange accents on deep navy. */
    val PICARD = LcarsPalette(
        id = "PICARD", name = "Picard", era = "2399 · Cool blues and lilacs on deep navy",
        panel = Color(0xFF0A0F1E), panelEdge = Color(0xFF26324F),
        ice = Color(0xFF99CCFF), sky = Color(0xFFAABBFF), bluey = Color(0xFF5B78E6),
        lilac = Color(0xFFCC99FF), violet = Color(0xFF9977CC), peach = Color(0xFFFFBB99),
        butterscotch = Color(0xFFFF9966), tangerine = Color(0xFFFF8833), gold = Color(0xFFFFAA00),
        mars = Color(0xFFEE4444), gray = Color(0xFF7A7F9A), moonlight = Color(0xFFE4E8F2), dim = Color(0xFF2E3348),
    )

    /** The Next Generation (2364): the classic warm oranges, peach and lavender. */
    val TNG = LcarsPalette(
        id = "TNG", name = "TNG Classic", era = "2364 · Warm oranges, peach and lavender",
        panel = Color(0xFF120C14), panelEdge = Color(0xFF3E2C42),
        ice = Color(0xFF9999FF), sky = Color(0xFFCC99CC), bluey = Color(0xFF8888DD),
        lilac = Color(0xFFCC6699), violet = Color(0xFFAA77CC), peach = Color(0xFFFFCC99),
        butterscotch = Color(0xFFFF9966), tangerine = Color(0xFFFF9900), gold = Color(0xFFFFCC66),
        mars = Color(0xFFDD5555), gray = Color(0xFF9A8AA0), moonlight = Color(0xFFFFEEDD), dim = Color(0xFF3A2C3E),
    )

    /** Nemesis-era starship blue (2379): cold blue panels with gold highlights. */
    val NEMESIS = LcarsPalette(
        id = "NEMESIS", name = "Nemesis Blue", era = "2379 · Cold blue panels, gold highlights",
        panel = Color(0xFF050B1C), panelEdge = Color(0xFF223459),
        ice = Color(0xFFA8C8FF), sky = Color(0xFF8FB4FF), bluey = Color(0xFF5577FF),
        lilac = Color(0xFF88A8FF), violet = Color(0xFF6E8CDB), peach = Color(0xFFC8D8FF),
        butterscotch = Color(0xFF7AA2FF), tangerine = Color(0xFF6B93FF), gold = Color(0xFFFFCC66),
        mars = Color(0xFFFF5555), gray = Color(0xFF7A86A6), moonlight = Color(0xFFE6EEFF), dim = Color(0xFF1F2A44),
    )

    /** Lower Decks (2380): bright, saturated and playful. */
    val LOWER_DECKS = LcarsPalette(
        id = "LOWER_DECKS", name = "Lower Decks", era = "2380 · Bright, saturated and playful",
        panel = Color(0xFF0C0C18), panelEdge = Color(0xFF303050),
        ice = Color(0xFF66CCFF), sky = Color(0xFF88BBFF), bluey = Color(0xFF4F7BFF),
        lilac = Color(0xFFCC77FF), violet = Color(0xFFA066EE), peach = Color(0xFFFFCC77),
        butterscotch = Color(0xFFFF9944), tangerine = Color(0xFFFF7722), gold = Color(0xFFFFCC00),
        mars = Color(0xFFFF4444), gray = Color(0xFF8080A0), moonlight = Color(0xFFF2F2FF), dim = Color(0xFF2C2C40),
    )

    val all = listOf(PICARD, TNG, NEMESIS, LOWER_DECKS)

    fun byId(id: String?): LcarsPalette = all.firstOrNull { it.id == id } ?: PICARD
}

/** The active LCARS colours. Backed by Compose state, so changing [palette] recolours every screen at once. */
object Lcars {
    var palette: LcarsPalette by mutableStateOf(LcarsPalettes.PICARD)

    val Black = Color(0xFF000000)
    val Panel get() = palette.panel
    val PanelEdge get() = palette.panelEdge
    val Ice get() = palette.ice
    val Sky get() = palette.sky
    val Bluey get() = palette.bluey
    val Lilac get() = palette.lilac
    val Violet get() = palette.violet
    val Peach get() = palette.peach
    val Butterscotch get() = palette.butterscotch
    val Tangerine get() = palette.tangerine
    val Gold get() = palette.gold
    val Mars get() = palette.mars
    val Gray get() = palette.gray
    val Moonlight get() = palette.moonlight
    val Dim get() = palette.dim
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
