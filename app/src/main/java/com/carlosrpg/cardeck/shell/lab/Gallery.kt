package com.carlosrpg.cardeck.shell.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.model.ThemeMode
import com.carlosrpg.cardeck.theme.AppChip
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.CheckRow
import com.carlosrpg.cardeck.theme.DeckBar
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckSlider
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.DialogFrame
import com.carlosrpg.cardeck.theme.Flag
import com.carlosrpg.cardeck.theme.Gauge
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Heading
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.LevelBars
import com.carlosrpg.cardeck.theme.ListRow
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.Pager
import com.carlosrpg.cardeck.theme.ProgressLine
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Stepper
import com.carlosrpg.cardeck.theme.TextLine
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Wallpaper
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.isDark

/** Every shared control in a skin and a mode chosen here, with invented values. It changes neither the car nor the user's settings. */
@Composable
internal fun Gallery(onClose: () -> Unit) {
    var skin by rememberSaveable { mutableStateOf(Skin.AURORA) }
    var mode by rememberSaveable { mutableStateOf(ThemeMode.DARK) }
    var over by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler { if (over != null) over = null else onClose() }
    DeckTheme(skin, mode.isDark()) {
        Wallpaper()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = spacedBy(Space.gap)) {
            item {
                DeckCard(Modifier.fillMaxWidth()) {
                    Segments(skinNames.map { stringResource(it) }, skin.ordinal) { skin = Skin.entries[it] }
                    Row(horizontalArrangement = spacedBy(Space.gap)) {
                        Segments(modeNames.map { stringResource(it) }, mode.ordinal, Modifier.weight(1f)) { mode = ThemeMode.entries[it] }
                        BigButton(stringResource(R.string.gallery_sheet)) { over = R.string.gallery_sheet }
                        BigButton(stringResource(R.string.gallery_dialog)) { over = R.string.gallery_dialog }
                        IconButton(DeckIcon.CLOSE, stringResource(R.string.close), onClick = onClose)
                    }
                }
            }
            item { Cards() }
            item { Bar() }
            item { Controls() }
            item { Rail() }
            item { States() }
            item { Lists() }
            item { Heading(stringResource(R.string.gallery_icons)) }
            items(DeckIcon.entries.chunked(12)) { line ->
                DeckCard(Modifier.fillMaxWidth()) {
                    Row { line.forEach { Box(Modifier.weight(1f), Alignment.Center) { Glyph(it, label = it.name, size = 34) } } }
                }
            }
        }
        when (over) {
            R.string.gallery_sheet -> Box(Modifier.fillMaxSize().padding(14.dp), Alignment.BottomCenter) {
                SheetFrame(stringResource(R.string.gallery_sheet), Modifier.fillMaxWidth(), onClose = { over = null }) { Tiles() }
            }
            R.string.gallery_dialog -> Warning { over = null }
        }
    }
}

private val skinNames = listOf(
    R.string.skin_aurora, R.string.skin_chrono, R.string.skin_horizon, R.string.skin_trail, R.string.skin_matrix, R.string.skin_blocks,
)
private val modeNames = listOf(R.string.mode_dark, R.string.mode_light, R.string.mode_auto)

@Composable
private fun Cards() = Column(verticalArrangement = spacedBy(Space.gap)) {
    var temperature by remember { mutableIntStateOf(22) }
    var assist by remember { mutableStateOf(listOf(true, true, false)) }
    Row(Modifier.height(284.dp), spacedBy(Space.gap)) {
        val card = Modifier.weight(1f).fillMaxHeight()
        DeckCard(card, BuiltinCard.CLIMATE, stringResource(R.string.gallery_climate), stringResource(R.string.gallery_fan_level, 3)) {
            Gauge((temperature - 16) / 14f, "$temperature°", stringResource(R.string.gallery_climate), Modifier.weight(1f).fillMaxWidth())
            Row(horizontalArrangement = spacedBy(8.dp)) {
                val name = stringResource(R.string.gallery_temperature)
                val button = Modifier.weight(1f)
                IconButton(DeckIcon.MINUS, stringResource(R.string.less, name), button, enabled = temperature > 16) { temperature-- }
                IconButton(DeckIcon.PLUS, stringResource(R.string.more, name), button, enabled = temperature < 30) { temperature++ }
            }
        }
        DeckCard(card, BuiltinCard.AUTONOMY, stringResource(R.string.gallery_range)) {
            Gauge(.72f, "612", stringResource(R.string.gallery_range), Modifier.weight(1f).fillMaxWidth(), second = .45f, unit = "km")
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Numeral("72%", 28, color = DeckTheme.colors.accentText)
                    Words(stringResource(R.string.gallery_battery), size = TextSize.SMALL, color = DeckTheme.colors.muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Numeral("45%", 28, color = DeckTheme.colors.accent2Text)
                    Words(stringResource(R.string.gallery_tank), size = TextSize.SMALL, color = DeckTheme.colors.muted)
                }
            }
        }
        DeckCard(card, BuiltinCard.CLOCK, stringResource(R.string.gallery_date)) {
            Box(Modifier.weight(1f), Alignment.CenterStart) { Numeral("20:14", 82) }
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) { Numeral("19°", 44) }
                Words(stringResource(R.string.gallery_sky), color = DeckTheme.colors.muted, size = TextSize.LABEL)
            }
        }
    }
    DeckCard(Modifier.fillMaxWidth(), BuiltinCard.MEDIA) {
        Row(horizontalArrangement = spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), spacedBy(4.dp)) {
                Words(stringResource(R.string.gallery_source), size = TextSize.LABEL, color = DeckTheme.colors.muted)
                Heading(stringResource(R.string.gallery_song), size = TextSize.TITLE, maxLines = 1)
                Words(stringResource(R.string.gallery_artist), color = DeckTheme.colors.muted)
                ProgressLine(.38f, Modifier.padding(top = 8.dp))
            }
            Row(horizontalArrangement = spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(DeckIcon.PREVIOUS, stringResource(R.string.gallery_previous), Modifier.size(68.dp)) {}
                IconButton(
                    DeckIcon.PAUSE, stringResource(R.string.gallery_play), Modifier.size(84.dp), main = true, size = 34,
                    shape = DeckTheme.style.play,
                ) {}
                IconButton(DeckIcon.NEXT, stringResource(R.string.gallery_next), Modifier.size(68.dp)) {}
            }
        }
    }
    // As in the first layout: six cells wide and one high.
    DeckCard(Modifier.fillMaxWidth().height(75.dp), BuiltinCard.MEDIA, padding = PaddingValues(0.dp)) {
        Row(Modifier.weight(1f).padding(start = 18.dp, end = 12.dp), spacedBy(4.dp), Alignment.CenterVertically) {
            Heading(stringResource(R.string.gallery_song), Modifier.padding(end = 8.dp), size = 20, maxLines = 1)
            Words(stringResource(R.string.gallery_artist), Modifier.weight(1f), color = DeckTheme.colors.muted, maxLines = 1)
            val button = Modifier.size(58.dp)
            IconButton(DeckIcon.PREVIOUS, stringResource(R.string.gallery_previous), button, fill = Color.Transparent) {}
            IconButton(DeckIcon.PAUSE, stringResource(R.string.gallery_play), button, size = 30, fill = Color.Transparent) {}
            IconButton(DeckIcon.NEXT, stringResource(R.string.gallery_next), button, fill = Color.Transparent) {}
        }
        ProgressLine(.38f)
    }
    Row(Modifier.height(270.dp), spacedBy(Space.gap)) {
        DeckCard(Modifier.weight(1f).fillMaxHeight(), BuiltinCard.ASSIST, stringResource(R.string.gallery_assist)) {
            listOf(
                DeckIcon.BRAKE to R.string.gallery_brake, DeckIcon.AUTO_HOLD to R.string.gallery_hold,
                DeckIcon.LANE to R.string.gallery_lane,
            ).forEachIndexed { i, (icon, name) ->
                ToggleRow(stringResource(name), assist[i], icon = icon) { on ->
                    assist = assist.toMutableList().also { it[i] = on }
                }
            }
        }
        DeckCard(Modifier.weight(1f).fillMaxHeight(), BuiltinCard.TRIPS, stringResource(R.string.gallery_trip), "38 min") {
            Numeral("23,4", 72, unit = "km")
            ProgressLine(.6f)
            Numeral("15,2", 28, unit = "kWh/100")
        }
    }
}

@Composable
private fun Bar() {
    var temperature by remember { mutableIntStateOf(22) }
    var fan by remember { mutableIntStateOf(3) }
    var layout by remember { mutableIntStateOf(0) }
    DeckBar(Modifier.height(96.dp)) {
        Pager(stringResource(R.string.gallery_layout), 3, layout) { layout = (layout + it).mod(3) }
        Stepper(
            "$temperature°", stringResource(R.string.gallery_temperature), canLess = temperature > 16, canMore = temperature < 30,
            onLess = { temperature-- }, onMore = { temperature++ },
        )
        Stepper(
            "$fan", stringResource(R.string.gallery_fan), icon = DeckIcon.FAN, canLess = fan > 1, canMore = fan < 10,
            onLess = { fan-- }, onMore = { fan++ },
        )
        Stepper("", stringResource(R.string.gallery_volume), icon = DeckIcon.VOLUME, onLess = {}, onMore = {})
    }
}

@Composable
private fun Controls() {
    var share by remember { mutableFloatStateOf(.38f) }
    var fan by remember { mutableIntStateOf(3) }
    Row(Modifier.height(124.dp), spacedBy(Space.gap)) {
        val rail = Modifier.size(92.dp, 124.dp)
        RailButton(DeckIcon.HOME, stringResource(R.string.rail_home), rail, on = true, fixed = true) {}
        RailButton(DeckIcon.BACK, stringResource(R.string.rail_back), rail, fixed = true) {}
        RailButton(DeckIcon.CLUSTER, "Cluster", rail, on = true) {}
        RailButton(DeckIcon.MESSAGE, stringResource(R.string.gallery_messages), rail) {}
        DeckCard(Modifier.weight(1f).fillMaxHeight(), BuiltinCard.CLIMATE, stringResource(R.string.gallery_fan_level, fan)) {
            LevelBars(fan, 10, stringResource(R.string.gallery_fan)) { fan = it }
        }
        DeckCard(Modifier.weight(1f).fillMaxHeight(), BuiltinCard.MEDIA, stringResource(R.string.gallery_position)) {
            DeckSlider(share, stringResource(R.string.gallery_position)) { share = it }
        }
    }
}

/** The longest names of the rail, on buttons as high as ten of them are on a portrait and on a landscape screen. */
@Composable
private fun Rail() = Column(verticalArrangement = spacedBy(7.dp)) {
    for (height in listOf(95, 65)) Row(horizontalArrangement = spacedBy(7.dp)) {
        listOf(
            DeckIcon.ANDROID_AUTO to "Android Auto", DeckIcon.NOTIFICATIONS to stringResource(R.string.gallery_notifications),
            DeckIcon.SETTINGS to stringResource(R.string.gallery_settings), DeckIcon.MESSAGE to stringResource(R.string.gallery_messages),
            DeckIcon.RECIRCULATION to stringResource(R.string.gallery_recirculation), DeckIcon.CLOSE to stringResource(R.string.leave),
        ).forEach { (icon, name) -> RailButton(icon, name, Modifier.size(91.dp, height.dp)) {} }
    }
}

/** The same controls as they are, disabled, and without a value from the car. */
@Composable
private fun States() = SheetFrame(stringResource(R.string.gallery_states), Modifier.fillMaxWidth()) {
    Row(horizontalArrangement = spacedBy(Space.gap)) {
        val button = Modifier.weight(1f)
        BigButton(stringResource(R.string.gallery_normal), button) {}
        BigButton(stringResource(R.string.gallery_main), button, main = true, icon = DeckIcon.CHECK) {}
        BigButton(stringResource(R.string.gallery_disabled), button, enabled = false) {}
        BigButton(stringResource(R.string.gallery_disabled), button, main = true, enabled = false) {}
    }
    Row(horizontalArrangement = spacedBy(Space.gap), verticalAlignment = Alignment.CenterVertically) {
        val name = stringResource(R.string.gallery_temperature)
        Stepper("16°", name, canLess = false, onLess = {}, onMore = {})
        Stepper("22°", name, enabled = false, onLess = {}, onMore = {})
        Stepper(null, name, onLess = {}, onMore = {})
        Gauge(null, "–", name, Modifier.weight(1f).height(110.dp))
    }
    ToggleRow(stringResource(R.string.gallery_disabled), true, icon = DeckIcon.BRAKE, filled = true, enabled = false) {}
    ToggleRow(stringResource(R.string.unavailable), null, icon = DeckIcon.BRAKE, filled = true) {}
    Row(horizontalArrangement = spacedBy(Space.gap)) {
        DeckSlider(.4f, stringResource(R.string.gallery_disabled), Modifier.weight(1f), enabled = false) {}
        DeckSlider(null, stringResource(R.string.unavailable), Modifier.weight(1f)) {}
        LevelBars(null, 10, stringResource(R.string.unavailable), Modifier.weight(1f)) {}
    }
}

@Composable
private fun Lists() = SheetFrame(stringResource(R.string.gallery_lists), Modifier.fillMaxWidth(), action = { Flag(true) }) {
    var widgets by remember { mutableStateOf(true) }
    var text by remember { mutableStateOf("") }
    Tiles()
    ListRow(
        "Waze", detail = stringResource(R.string.gallery_on_screen), selected = true, leading = { Glyph(DeckIcon.NAVIGATE, size = 34) },
        trailing = { Glyph(DeckIcon.CHEVRON_RIGHT) },
    ) {}
    ToggleRow(stringResource(R.string.gallery_widgets), widgets, filled = true) { widgets = it }
    Row(horizontalArrangement = spacedBy(Space.gap)) {
        TextLine(text, stringResource(R.string.gallery_find), Modifier.weight(1f), DeckIcon.SEARCH) { text = it }
        AppChip({ Glyph(DeckIcon.NAVIGATE) }, "Waze", stringResource(R.string.gallery_app_label), many = true) {}
    }
}

@Composable
private fun Tiles() {
    var chosen by remember { mutableIntStateOf(0) }
    Row(horizontalArrangement = spacedBy(Space.gap)) {
        listOf(
            DeckIcon.NAVIGATE to "Waze", DeckIcon.FILES to stringResource(R.string.gallery_files), DeckIcon.ANDROID_AUTO to "Android Auto",
            DeckIcon.CARPLAY to "CarPlay",
        ).forEachIndexed { i, (icon, name) ->
            Tile(name, Modifier.weight(1f).height(112.dp), i == chosen, enabled = i < 3, onClick = { chosen = i }) {
                Glyph(icon, size = 32)
            }
        }
    }
}

@Composable
private fun Warning(onClose: () -> Unit) {
    var silent by remember { mutableStateOf(false) }
    DialogFrame(
        stringResource(R.string.gallery_dialog_title), stringResource(R.string.gallery_dialog_text),
        extra = { CheckRow(stringResource(R.string.gallery_dialog_check), silent) { silent = it } },
        actions = {
            val button = Modifier.weight(1f).fillMaxHeight()
            BigButton(stringResource(R.string.gallery_dialog_audio), button, main = true, onClick = onClose)
            BigButton(stringResource(R.string.gallery_dialog_keep), button, onClick = onClose)
        },
    )
}
