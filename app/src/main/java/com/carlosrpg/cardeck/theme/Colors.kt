package com.carlosrpg.cardeck.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.Skin

/**
 * The colours in force where a control is drawn; a card or the dock may bring its own (see [DeckPalette]). The values are the
 * prototype's, except where its text was below 4.5:1 (`ContrastTest`).
 */
data class DeckColors(
    val background: Color,
    /** May be translucent: the wallpaper shows through, not blurred as in the prototype. */
    val card: Color,
    /** Sheets, dialogs, pages and the fixed rail buttons. */
    val solid: Color,
    val dock: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    /** The fill of a button, over a card or [solid]. */
    val button: Color,
    /** The empty part of a gauge or a bar, and the flag of what is off. */
    val track: Color,
    val accent: Color,
    val onAccent: Color,
    val accent2: Color,
    /** The two accents as text. */
    val accentText: Color,
    val accent2Text: Color,
    val artBack: Color,
    val artMain: Color,
    val artSecond: Color,
) {
    /** For what is wrong with the car or was not done. The accents cannot say it: they are violet or green in some skins. */
    val warning get() = if (text.luminance() > .5f) Color(0xFFFFB4A6) else Color(0xFF8F1810)
}

/** One skin in one mode. [cards]: the card types with colours of their own; [dock]: the colours on the dock. */
class DeckPalette(val base: DeckColors, val dock: DeckColors = base, private val cards: Map<BuiltinCard, DeckColors> = emptyMap()) {
    fun card(type: BuiltinCard?) = cards[type] ?: base
    val all get() = listOf(base) + cards.values
}

/** The label and the switcher over an app's window: they follow the mode, not the skin. */
class WindowColors(val back: Color, val text: Color, val route: Color, val onRoute: Color)

internal val WindowDark = WindowColors(Color(0xFF0C1117), Color(0xFFF2F6FA), Color(0xFF4F9DFF), Color(0xFF06121F))
internal val WindowLight = WindowColors(Color.White, Color(0xFF121820), Color(0xFF1F6FE5), Color.White)

fun palette(skin: Skin, dark: Boolean): DeckPalette = when (skin) {
    Skin.AURORA -> DeckPalette(if (dark) AuroraDark else AuroraLight)
    Skin.CHRONO -> DeckPalette(if (dark) ChronoDark else ChronoLight)
    Skin.HORIZON -> DeckPalette(if (dark) HorizonDark else HorizonLight)
    Skin.TRAIL -> DeckPalette(if (dark) TrailDark else TrailLight)
    Skin.MATRIX -> DeckPalette(if (dark) MatrixDark else MatrixLight)
    Skin.BLOCKS -> if (dark) blocksDark() else blocksLight()
}

/** In Blocks every function owns a colour. Cards the prototype does not have: the car mode, consumption and weather
 * take the one of their nearest relative, and the others (navigation, tyres, messages, notifications, favourites) the plain one. */
private fun byFunction(
    energy: DeckColors, climate: DeckColors, media: DeckColors, clock: DeckColors, assist: DeckColors, trip: DeckColors,
) = mapOf(
    BuiltinCard.AUTONOMY to energy, BuiltinCard.CAR_MODE to energy, BuiltinCard.CONSUMPTION to energy,
    BuiltinCard.CLIMATE to climate,
    BuiltinCard.MEDIA to media,
    BuiltinCard.CLOCK to clock, BuiltinCard.WEATHER to clock,
    BuiltinCard.ASSIST to assist,
    BuiltinCard.TRIPS to trip,
)

private fun blocksLight(): DeckPalette {
    fun of(back: Long) = BlocksLight.copy(card = Color(back), muted = Color(0xFF40385A))
    return DeckPalette(
        BlocksLight,
        dock = BlocksLight.copy(
            text = Color.White, muted = Color(0xFFCFC6E2), button = Color(0x1FFFFFFF), track = Color(0x40FFFFFF),
            accent = Color(0xFFFFD23F), onAccent = Color(0xFF1E1730), accentText = Color(0xFFFFD23F),
            accent2 = Color(0xFFFF8FB8), accent2Text = Color(0xFFFFA6C7),
        ),
        cards = byFunction(
            energy = of(0xFFB8E986), climate = of(0xFF9FD6FF), media = of(0xFFFFB58A),
            clock = of(0xFFFFE27A), assist = of(0xFFD9C8FF), trip = of(0xFFFFC2DA),
        ),
    )
}

private fun blocksDark(): DeckPalette {
    fun of(back: Long, muted: Long, accent: Long = 0xFFFFD23F, onAccent: Long = 0xFF241A00) = BlocksDark.copy(
        card = Color(back), muted = Color(muted), accent = Color(accent), accentText = Color(accent), onAccent = Color(onAccent),
    )
    return DeckPalette(
        BlocksDark,
        cards = byFunction(
            energy = of(0xFF1F4A35, 0xFFBCD9C8, 0xFF8FF0A4, 0xFF062B14), climate = of(0xFF1B3F6B, 0xFFBFD3EA, 0xFF8ED0FF, 0xFF04223F),
            media = of(0xFF6B2D1B, 0xFFEFC9BB, 0xFFFFB08A, 0xFF3A1206), clock = of(0xFF4D3B0E, 0xFFE3D4A5),
            assist = of(0xFF432E75, 0xFFD5C8F0, 0xFFCDB5FF, 0xFF1F0F47), trip = of(0xFF672247, 0xFFEFC3D6, 0xFFFFA6CB, 0xFF33071D),
        ),
    )
}

private val AuroraDark = DeckColors(
    background = Color(0xFF04090F), card = Color(0xB30A141C), solid = Color(0xFF0D1820), dock = Color(0xF20B151D),
    line = Color(0x1CBFF5E0), text = Color(0xFFECF7F4), muted = Color(0xFFA3B7B6), button = Color(0x12D6FFF0),
    track = Color(0x1FD6FFF0), accent = Color(0xFF5FF0B4), onAccent = Color(0xFF03291C), accent2 = Color(0xFFA78BFA),
    accentText = Color(0xFF5FF0B4), accent2Text = Color(0xFFBBA6FF), artBack = Color(0xFF16283A), artMain = Color(0xFF5FF0B4),
    artSecond = Color(0xFF8F6DF2),
)

private val AuroraLight = DeckColors(
    background = Color(0xFFDCEBEE), card = Color(0xA8FFFFFF), solid = Color(0xFFFBFEFE), dock = Color(0xF2FFFFFF),
    line = Color(0x140B3B3B), text = Color(0xFF0C2427), muted = Color(0xFF4C6468), button = Color(0x0F0B3B3B),
    track = Color(0x1C0B3B3B), accent = Color(0xFF0C7D5B), onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFF6B4FD0),
    accentText = Color(0xFF0A6E50), accent2Text = Color(0xFF5D42C0), artBack = Color(0xFFBFE4E2), artMain = Color(0xFF0C7D5B),
    artSecond = Color(0xFF6B4FD0),
)

private val ChronoDark = DeckColors(
    background = Color(0xFF111211), card = Color(0xFF1A1B1A), solid = Color(0xFF1F201F), dock = Color(0xFF1F201F),
    line = Color(0x2BECE4CF), text = Color(0xFFF0E8D4), muted = Color(0xFFAAA390), button = Color(0x12F0E8D4),
    track = Color(0x33F0E8D4), accent = Color(0xFFFF6A2B), onAccent = Color(0xFF1A0B03), accent2 = Color(0xFFE9C46A),
    accentText = Color(0xFFFF8650), accent2Text = Color(0xFFE9C46A), artBack = Color(0xFF0C0C0C), artMain = Color(0xFFF0E8D4),
    artSecond = Color(0xFFFF6A2B),
)

private val ChronoLight = DeckColors(
    background = Color(0xFFC9CCCE), card = Color(0xFFF3F3F0), solid = Color(0xFFF7F7F4), dock = Color(0xFFF7F7F4),
    line = Color(0x2E14181C), text = Color(0xFF14181C), muted = Color(0xFF555C62), button = Color(0x0F14181C),
    track = Color(0x3314181C), accent = Color(0xFFC23A0A), onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFF1D4F8C),
    accentText = Color(0xFFB03408), accent2Text = Color(0xFF1D4F8C), artBack = Color(0xFF14181C), artMain = Color(0xFFF3F3F0),
    artSecond = Color(0xFFC23A0A),
)

private val HorizonDark = DeckColors(
    background = Color(0xFF1B1B3A), card = Color(0xCC121430), solid = Color(0xFF181A35), dock = Color(0xEE12142C),
    line = Color(0x24FFFFFF), text = Color(0xFFFFF6EE), muted = Color(0xFFCBC5D8), button = Color(0x17FFFFFF),
    track = Color(0x2BFFFFFF), accent = Color(0xFFFFB067), onAccent = Color(0xFF331500), accent2 = Color(0xFFFF7F8E),
    accentText = Color(0xFFFFBD80), accent2Text = Color(0xFFFF9CA7), artBack = Color(0xFF3B2B5C), artMain = Color(0xFFFF7F8E),
    artSecond = Color(0xFFFFB067),
)

private val HorizonLight = DeckColors(
    background = Color(0xFFCFE4EC), card = Color(0xD1FFFFFC), solid = Color(0xFFFFFFFC), dock = Color(0xF2FFFFFC),
    line = Color(0xC0FFFFFF), text = Color(0xFF1C2E3C), muted = Color(0xFF4A5E6D), button = Color(0x121C4A63),
    track = Color(0x261C4A63), accent = Color(0xFFB3480C), onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFF1F6F86),
    accentText = Color(0xFF9A3C08), accent2Text = Color(0xFF1A6479), artBack = Color(0xFFBCDCE6), artMain = Color(0xFFE98A4B),
    artSecond = Color(0xFF2C7F95),
)

private val TrailDark = DeckColors(
    background = Color(0xFF161A12), card = Color(0xE81E2418), solid = Color(0xFF20271A), dock = Color(0xFF20271A),
    line = Color(0x33D7DCB8), text = Color(0xFFEEF0DC), muted = Color(0xFFA6AD8F), button = Color(0x14D7DCB8),
    track = Color(0x2ED7DCB8), accent = Color(0xFFE8B321), onAccent = Color(0xFF201800), accent2 = Color(0xFF8FBF5A),
    accentText = Color(0xFFE8B321), accent2Text = Color(0xFFA1D06B), artBack = Color(0xFF2C3522), artMain = Color(0xFFE8B321),
    artSecond = Color(0xFF8FBF5A),
)

private val TrailLight = DeckColors(
    background = Color(0xFFE2DCC5), card = Color(0xEEF3EFE0), solid = Color(0xFFF5F1E4), dock = Color(0xFFF5F1E4),
    line = Color(0x453B401F), text = Color(0xFF262B15), muted = Color(0xFF5A5F42), button = Color(0x143B401F),
    track = Color(0x2E3B401F), accent = Color(0xFFB5400F), onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFF4A6B1E),
    accentText = Color(0xFFA5390C), accent2Text = Color(0xFF44631B), artBack = Color(0xFFD3CCA9), artMain = Color(0xFFB5400F),
    artSecond = Color(0xFF4A6B1E),
)

private val MatrixDark = DeckColors(
    background = Color(0xFF000000), card = Color(0xFF111111), solid = Color(0xFF161616), dock = Color(0xFF161616),
    line = Color(0x1AFFFFFF), text = Color(0xFFFFFFFF), muted = Color(0xFFA3A3A3), button = Color(0x14FFFFFF),
    track = Color(0x2BFFFFFF), accent = Color(0xFFFFFFFF), onAccent = Color(0xFF000000), accent2 = Color(0xFFFF3B30),
    accentText = Color(0xFFFFFFFF), accent2Text = Color(0xFFFF6A60), artBack = Color(0xFF000000), artMain = Color(0xFFFFFFFF),
    artSecond = Color(0xFFFF3B30),
)

private val MatrixLight = DeckColors(
    background = Color(0xFFDCDCD9), card = Color(0xFFF6F6F4), solid = Color(0xFFFBFBF9), dock = Color(0xFFFBFBF9),
    line = Color(0x14000000), text = Color(0xFF0B0B0B), muted = Color(0xFF5C5C5A), button = Color(0x0F000000),
    track = Color(0x26000000), accent = Color(0xFF0B0B0B), onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFFD3180D),
    accentText = Color(0xFF0B0B0B), accent2Text = Color(0xFFC3150B), artBack = Color(0xFFE4E4E0), artMain = Color(0xFF0B0B0B),
    artSecond = Color(0xFFD3180D),
)

private val BlocksDark = DeckColors(
    background = Color(0xFF17131F), card = Color(0xFF2A2338), solid = Color(0xFF2A2338), dock = Color(0xFF2A2338),
    line = Color.Transparent, text = Color(0xFFFBF3FF), muted = Color(0xFFC6B9D6), button = Color(0x17FFFFFF),
    track = Color(0x2EFFFFFF), accent = Color(0xFFFFD23F), onAccent = Color(0xFF241A00), accent2 = Color(0xFFFF8FB8),
    accentText = Color(0xFFFFD23F), accent2Text = Color(0xFFFFA6C7), artBack = Color(0xFF3A2A10), artMain = Color(0xFFFF7A4D),
    artSecond = Color(0xFFFFD23F),
)

private val BlocksLight = DeckColors(
    background = Color(0xFFF6EFE9), card = Color(0xFFFFFFFF), solid = Color(0xFFFFFFFF), dock = Color(0xFF1E1730),
    line = Color.Transparent, text = Color(0xFF1E1730), muted = Color(0xFF574D6B), button = Color(0x121E1730),
    track = Color(0x2B1E1730), accent = Color(0xFF1E1730), onAccent = Color(0xFFFFFFFF), accent2 = Color(0xFFB3245C),
    accentText = Color(0xFF1E1730), accent2Text = Color(0xFF9C1C4E), artBack = Color(0xFFFF9A6B), artMain = Color(0xFF1E1730),
    artSecond = Color(0xFFFFE27A),
)
