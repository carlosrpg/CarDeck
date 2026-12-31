package com.carlosrpg.cardeck.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.carlosrpg.cardeck.model.Skin
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/** Every text the controls draw is at least 4.5:1 on what is behind it, in the six skins, dark and light. */
class ContrastTest {
    private val poor = mutableListOf<String>()

    private fun check(what: String, ink: Color, back: Color) {
        val (a, b) = listOf(ink.compositeOver(back).luminance(), back.luminance()).sortedDescending()
        val contrast = (a + .05) / (b + .05)
        if (contrast < 4.5) poor += "$what %.2f".format(contrast)
    }

    /** What the controls draw on a surface of [colors]. */
    private fun surface(what: String, colors: DeckColors, back: Color) {
        check("$what text", colors.text, back)
        check("$what muted", colors.muted, back)
        check("$what accent", colors.accentText, back)
        check("$what accent 2", colors.accent2Text, back)
        check("$what warning", colors.warning, back)
        check("$what main button", colors.onAccent, colors.accent)
        check("$what flag off", colors.text, colors.track.compositeOver(back))
        colors.button.compositeOver(back).let {
            check("$what button", colors.text, it)
            check("$what button detail", colors.muted, it)
            check("$what button accent", colors.accentText, it)
            check("$what button warning", colors.warning, it)
            check("$what button flag off", colors.text, colors.track.compositeOver(it))
        }
    }

    @Test
    fun `text is readable in all twelve looks`() {
        for (skin in Skin.entries) for (dark in listOf(true, false)) {
            val name = "$skin ${if (dark) "dark" else "light"}"
            val palette = palette(skin, dark)
            val walls = wallpaperColors(skin, palette.base)
            palette.all.forEachIndexed { i, colors ->
                walls.forEach { wall -> surface("$name card $i on ${wall.hex()}", colors, colors.card.compositeOver(wall)) }
            }
            surface("$name solid", palette.base, palette.base.solid)
            surface("$name notice", palette.base, palette.base.card.compositeOver(palette.base.solid))
            walls.forEach { surface("$name dock", palette.dock, palette.dock.dock.compositeOver(it)) }
            check("$name open page's button", palette.base.background, palette.base.text)
            // The status strip is at the top of the wallpaper: the sky's first colour, no crossing bands.
            val top = if (skin == Skin.HORIZON) walls.take(2) else walls.take(4)
            top.forEach { check("$name strip on ${it.hex()}", palette.base.text, it) }
        }
        for (window in listOf(WindowDark, WindowLight)) {
            check("window", window.text, window.back)
            check("window chosen", window.onRoute, window.route)
        }
        assertWithMessage(poor.joinToString("\n")).that(poor).isEmpty()
    }

    private fun Color.hex() = "%02x%02x%02x".format((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())
}
