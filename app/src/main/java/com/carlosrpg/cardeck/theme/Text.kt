package com.carlosrpg.cardeck.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.carlosrpg.cardeck.model.Skin

/** Text in the skin's font. */
@Composable
fun Words(
    text: String, modifier: Modifier = Modifier, size: Int = TextSize.BODY, bold: Boolean = false,
    color: Color = LocalContentColor.current, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE,
) = Text(
    text, modifier, color, fontSize = size.sp, lineHeight = (size * 1.25f).sp, fontFamily = DeckTheme.style.font,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

/** A title. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, size: Int = TextSize.PAGE, maxLines: Int = Int.MAX_VALUE) = Text(
    text, modifier, fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontFamily = DeckTheme.style.font,
    fontWeight = DeckTheme.style.heading, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

/** A value of the car or the clock, in the skin's digits: Matrix lights them as dots. [size] is a font size in every skin. */
@Composable
fun Numeral(text: String, size: Int, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val style = DeckTheme.style
    if (style.skin == Skin.MATRIX && size >= SMALLEST_DOTS && text.all { it in DotGlyphs }) return Dots(text, size, modifier, color)
    Text(
        text, modifier, color, fontSize = size.sp, lineHeight = (size * 1.05f).sp, fontFamily = style.font, fontWeight = style.number,
        letterSpacing = style.numberSpacing.em, maxLines = 1, softWrap = false,
    )
}

@Composable
private fun Dots(text: String, size: Int, modifier: Modifier, color: Color) {
    val glyphs = remember(text) { text.map(DotGlyphs::getValue) }
    // Capitals of the other fonts are about .72 of their size.
    val pitch = size * .72f / 7
    val columns = glyphs.sumOf { it[0].length + 1 } - 1
    Spacer(
        modifier.size((columns * pitch).dp, (size * .95f).dp).semantics { this.text = AnnotatedString(text) }.drawWithCache {
            val step = pitch.dp.toPx()
            val top = (this.size.height - 6 * step) / 2
            val lit = ArrayList<Offset>()
            var left = step / 2
            for (glyph in glyphs) {
                for ((y, row) in glyph.withIndex()) for ((x, c) in row.withIndex()) {
                    if (c == '#') lit += Offset(left + x * step, top + y * step)
                }
                left += (glyph[0].length + 1) * step
            }
            onDrawBehind { drawPoints(lit, PointMode.Points, color, step * .88f, StrokeCap.Round) }
        },
    )
}

/** Below this the dots run together, and the font is used. */
private const val SMALLEST_DOTS = 28

/** Seven rows each, top to bottom. */
internal val DotGlyphs: Map<Char, List<String>> = mapOf(
    '0' to ".###. #...# #...# #...# #...# #...# .###.",
    '1' to "..#.. .##.. ..#.. ..#.. ..#.. ..#.. .###.",
    '2' to ".###. #...# ....# ...#. ..#.. .#... #####",
    '3' to "####. ....# ....# .###. ....# ....# ####.",
    '4' to "#...# #...# #...# ##### ....# ....# ....#",
    '5' to "##### #.... ####. ....# ....# #...# .###.",
    '6' to ".###. #.... #.... ####. #...# #...# .###.",
    '7' to "##### ....# ...#. ..#.. ..#.. .#... .#...",
    '8' to ".###. #...# #...# .###. #...# #...# .###.",
    '9' to ".###. #...# #...# .#### ....# ....# .###.",
    ':' to ". . # . # . .",
    '.' to ". . . . . . #",
    ',' to ".. .. .. .. .# .# #.",
    '-' to "... ... ... ### ... ... ...",
    '–' to ".... .... .... #### .... .... ....",
    '°' to ".#. #.# .#. ... ... ... ...",
    '%' to "##..# ##..# ...#. ..#.. .#... #..## #..##",
    ' ' to ".. .. .. .. .. .. ..",
).mapValues { it.value.split(' ') }

/** One of [DeckIcon], in the colour of the text around it. [label] is null when a text beside it says the same. */
@Composable
fun Glyph(icon: DeckIcon, modifier: Modifier = Modifier, label: String? = null, size: Int = 26, color: Color = LocalContentColor.current) =
    Icon(icon.vector, label, modifier.size(size.dp), tint = color)
