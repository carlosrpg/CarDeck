package com.carlosrpg.cardeck.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.model.ThemeMode

/** The form of a skin, the same in both modes. All sizes are in the prototype's units (900 across the short side of the screen). */
class DeckStyle(
    val skin: Skin,
    val font: FontFamily,
    val heading: FontWeight,
    val number: FontWeight,
    /** Between the digits, in em. */
    val numberSpacing: Float,
    val card: CornerBasedShape,
    val button: Shape,
    /** For larger or smaller things than a button: tiles, fields, list rows. Never rounder than 24. */
    val tile: Shape,
    val dock: Shape,
    val flag: Shape,
    val art: Shape,
    /** The large play button. */
    val play: Shape,
    /** Behind an app's icon. */
    val appIcon: Shape,
    /** The line of a gauge, in its 200-unit drawing. */
    val gauge: Float,
)

/** Text sizes. The prototype's 13 and 14 are 15 and 18 here, to be read at arm's length. */
object TextSize {
    const val SMALL = 15
    const val LABEL = 18
    const val BODY = 18
    const val TITLE = 27
    const val PAGE = 32
}

/** Distances. */
object Space {
    /** Between cards, and between large buttons. */
    val gap = 12.dp
    /** Inside a card. */
    val card = 16.dp
    /** Inside a page, a sheet or a dialog. */
    val page = 22.dp
    /** The smallest side of anything that takes a touch: 90 pixels of the car's 1440. */
    val touch = 56.dp
}

private fun round(size: Int) = RoundedCornerShape(size.dp)
private val Circle = RoundedCornerShape(50)
private val Cut = CutCornerShape(topEnd = 22.dp, bottomStart = 22.dp)

// Only the system's families. A name the head unit does not have falls back to its default font.
internal val Condensed = DeviceFontFamilyName("sans-serif-condensed").let { name ->
    FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.Bold).map { Font(name, it) })
}

private fun styleOf(skin: Skin) = when (skin) {
    Skin.AURORA -> DeckStyle(
        skin, FontFamily.SansSerif, FontWeight.Medium, FontWeight.Light, -.03f, round(28), round(20), round(20), round(32),
        round(4), round(18), round(28), round(26), 9f,
    )
    Skin.CHRONO -> DeckStyle(
        skin, Condensed, FontWeight.Bold, FontWeight.Medium, -.01f, round(10), round(6), round(6), round(10),
        round(1), Circle, Circle, Circle, 3f,
    )
    Skin.HORIZON -> DeckStyle(
        skin, FontFamily.SansSerif, FontWeight.Bold, FontWeight.Bold, -.03f, round(34), round(24), round(24), round(46),
        round(5), round(22), Circle, round(26), 7f,
    )
    Skin.TRAIL -> DeckStyle(
        skin, FontFamily.SansSerif, FontWeight.Medium, FontWeight.Medium, -.02f, Cut, round(3), round(3), Cut,
        round(0), round(2), round(3), round(4), 12f,
    )
    Skin.MATRIX -> DeckStyle(
        skin, FontFamily.Monospace, FontWeight.Bold, FontWeight.Bold, -.06f, round(30), round(28), round(24), round(50),
        round(9), round(16), Circle, Circle, 6f,
    )
    Skin.BLOCKS -> DeckStyle(
        skin, FontFamily.SansSerif, FontWeight.Black, FontWeight.Black, -.05f, round(38), round(26), round(24), round(46),
        round(6), round(28), round(30), round(34), 10f,
    )
}

private val LocalStyle = staticCompositionLocalOf<DeckStyle> { error("no DeckTheme") }
private val LocalPalette = staticCompositionLocalOf<DeckPalette> { error("no DeckTheme") }
private val LocalColors = staticCompositionLocalOf<DeckColors> { error("no DeckTheme") }
private val LocalWindowColors = staticCompositionLocalOf<WindowColors> { error("no DeckTheme") }

object DeckTheme {
    /** Of the card or bar around the caller. */
    val colors: DeckColors @Composable @ReadOnlyComposable get() = LocalColors.current
    val style: DeckStyle @Composable @ReadOnlyComposable get() = LocalStyle.current
    val palette: DeckPalette @Composable @ReadOnlyComposable get() = LocalPalette.current
    val window: WindowColors @Composable @ReadOnlyComposable get() = LocalWindowColors.current
}

/** Where a page has its way out. */
val LocalDriver = staticCompositionLocalOf { DriverSide.LEFT }

@Composable
fun DeckTheme(skin: Skin, dark: Boolean, content: @Composable () -> Unit) {
    val palette = remember(skin, dark) { palette(skin, dark) }
    val style = remember(skin) { styleOf(skin) }
    CompositionLocalProvider(
        LocalStyle provides style, LocalPalette provides palette, LocalWindowColors provides if (dark) WindowDark else WindowLight,
    ) { WithColors(palette.base, content) }
}

/** The rest of the tree in [colors]. */
@Composable
internal fun WithColors(colors: DeckColors, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalColors provides colors, LocalContentColor provides colors.text, content = content)

/** AUTO follows the car's day and night. */
@Composable
fun ThemeMode.isDark() = when (this) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.AUTO -> isSystemInDarkTheme()
}
