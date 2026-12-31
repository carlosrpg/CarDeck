package com.carlosrpg.cardeck.shell.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.MockCar
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.cards.CardContent
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.model.ThemeMode
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.theme.AppHeader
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
import kotlinx.coroutines.launch

/**
 * Every shared control, and every card in all its sizes, in a skin and a mode chosen here. The values are those of a car of its own:
 * it changes neither the real one nor the user's settings.
 */
@Composable
internal fun Gallery(onClose: () -> Unit) {
    var skin by rememberSaveable { mutableStateOf(Skin.AURORA) }
    var mode by rememberSaveable { mutableStateOf(ThemeMode.DARK) }
    var over by rememberSaveable { mutableStateOf<Int?>(null) }
    var part by rememberSaveable { mutableIntStateOf(0) }
    BackHandler { if (over != null) over = null else onClose() }
    DeckTheme(skin, mode.isDark()) {
        Wallpaper()
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), spacedBy(Space.gap)) {
            DeckCard(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Segments(skinNames.map { stringResource(it) }, skin.ordinal) { skin = Skin.entries[it] }
                Row(horizontalArrangement = spacedBy(Space.gap)) {
                    Segments(modeNames.map { stringResource(it) }, mode.ordinal, Modifier.weight(1f)) { mode = ThemeMode.entries[it] }
                    BigButton(stringResource(R.string.gallery_sheet)) { over = R.string.gallery_sheet }
                    BigButton(stringResource(R.string.gallery_dialog)) { over = R.string.gallery_dialog }
                    IconButton(DeckIcon.CLOSE, stringResource(R.string.close), onClick = onClose)
                }
                // Six long names: two rows.
                val names = partNames.map { stringResource(it) }
                names.chunked(3).forEachIndexed { row, three -> Segments(three, part - row * 3, alike = names) { part = row * 3 + it } }
            }
            GalleryPart(part)
        }
        when (over) {
            R.string.gallery_sheet -> Box(Modifier.fillMaxSize().padding(14.dp), Alignment.BottomCenter) {
                SheetFrame(stringResource(R.string.gallery_sheet), Modifier.fillMaxWidth(), onClose = { over = null }) { Tiles() }
            }
            R.string.gallery_dialog -> Warning { over = null }
        }
    }
}

/** Where a part of the gallery starts: [item] is the first one of its list to be seen. For pictures by adb. */
internal class Start(
    val page: Int = 0, val content: Int = 0, val moving: Boolean = false, val right: Boolean = false, val item: Int = 0,
)

@Composable
internal fun GalleryPart(part: Int, start: Start = Start()) {
    when (part) {
        0 -> LazyColumn(
            state = rememberLazyListState(start.item), contentPadding = PaddingValues(bottom = 14.dp),
            verticalArrangement = spacedBy(Space.gap),
        ) {
            item { Examples() }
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
        3 -> CardStates(start)
        4, 5 -> PageSamples(if (part == 4) Grid.PORTRAIT else Grid.LANDSCAPE, start)
        else -> CardSizes(if (part == 1) Grid.PORTRAIT else Grid.LANDSCAPE, start)
    }
}

private val skinNames = listOf(
    R.string.skin_aurora, R.string.skin_chrono, R.string.skin_horizon, R.string.skin_trail, R.string.skin_matrix, R.string.skin_blocks,
)
private val modeNames = listOf(R.string.mode_dark, R.string.mode_light, R.string.mode_auto)
private val partNames = listOf(
    R.string.gallery_controls, R.string.gallery_cards_portrait, R.string.gallery_cards_landscape, R.string.gallery_card_states,
    R.string.gallery_pages_portrait, R.string.gallery_pages_landscape,
)

/** As large as they are beside the rail and the bar on the car's screen, held so or turned. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardSizes(grid: Grid, start: Start) {
    val scope = rememberCoroutineScope()
    val mock = remember { MockCar() }
    val installed = LocalContext.current.deck.apps.installed
    var silent by rememberSaveable { mutableStateOf(false) }
    var driver by rememberSaveable { mutableStateOf(if (start.right) DriverSide.RIGHT else DriverSide.LEFT) }
    var said by remember { mutableStateOf<Verdict?>(null) }
    val feeds = remember { Feeds() }
    val actions = remember {
        SampleActions(CarRepository(mock, scope, { Gear.P }), installed, feeds, scope, { driver }) { scope.launch { said = it() } }
    }
    val area = if (grid == Grid.PORTRAIT) PxRect(0, 0, 769, 1022) else PxRect(0, 0, 1069, 722)
    LazyColumn(
        state = rememberLazyListState(start.item), contentPadding = PaddingValues(bottom = 14.dp),
        verticalArrangement = spacedBy(Space.gap),
    ) {
        item {
            ToggleRow(stringResource(R.string.gallery_silent), silent, filled = true) {
                silent = it
                mock.silent = it
            }
            ToggleRow(stringResource(R.string.driver_right), driver == DriverSide.RIGHT, filled = true) {
                driver = if (it) DriverSide.RIGHT else DriverSide.LEFT
            }
            (said as? Verdict.Refused)?.let { Words(stringResource(it.reason.text)) }
        }
        items(BuiltinCard.entries) { card ->
            FlowRow(horizontalArrangement = spacedBy(Space.gap), verticalArrangement = spacedBy(Space.gap)) {
                card.sizes(grid).forEach { size ->
                    val place = grid.toPx(CellRect(1, 1, size.cols, size.rows), area, Space.gap.value.toInt())
                    Box(Modifier.size(place.width.dp, place.height.dp)) { CardContent(card, size, actions) }
                }
            }
        }
    }
}

@Composable
private fun Examples() = Column(verticalArrangement = spacedBy(Space.gap)) {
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
    DeckCard(Modifier.fillMaxWidth(), BuiltinCard.TRIPS, stringResource(R.string.gallery_trip), "38 min") {
        Numeral("23,4", 72, unit = "km")
        ProgressLine(.6f)
        Numeral("15,2", 28, unit = "kWh/100")
    }
}

@Composable
private fun Bar() {
    var temperature by remember { mutableIntStateOf(22) }
    var fan by remember { mutableIntStateOf(3) }
    var layout by remember { mutableIntStateOf(0) }
    DeckBar(Modifier.height(96.dp)) {
        Pager(stringResource(R.string.gallery_layout), 3, layout, onName = {}) { layout = (layout + it).mod(3) }
        Stepper(
            "$temperature°", stringResource(R.string.label_temperature), canLess = temperature > 16, canMore = temperature < 30,
            onLess = { temperature-- }, onMore = { temperature++ },
        )
        Stepper(
            "$fan", stringResource(R.string.label_fan), icon = DeckIcon.FAN, canLess = fan > 1, canMore = fan < 10,
            onLess = { fan-- }, onMore = { fan++ },
        )
        Stepper("", stringResource(R.string.label_volume), icon = DeckIcon.VOLUME, onLess = {}, onMore = {})
    }
}

@Composable
private fun Controls() {
    var share by remember { mutableFloatStateOf(.38f) }
    var fan by remember { mutableIntStateOf(3) }
    Row(Modifier.height(124.dp), spacedBy(Space.gap)) {
        val rail = Modifier.size(92.dp, 124.dp)
        RailButton(DeckIcon.APPS, stringResource(R.string.rail_apps), rail, on = true, fixed = true) {}
        RailButton(DeckIcon.OPEN_APPS, stringResource(R.string.rail_open), rail, fixed = true) {}
        RailButton(DeckIcon.CLUSTER, "Cluster", rail, on = true) {}
        RailButton(DeckIcon.MESSAGE, stringResource(R.string.gallery_messages), rail) {}
        DeckCard(Modifier.weight(1f).fillMaxHeight(), BuiltinCard.CLIMATE, stringResource(R.string.gallery_fan_level, fan)) {
            LevelBars(fan, 10, stringResource(R.string.label_fan)) { fan = it }
        }
        DeckCard(Modifier.weight(1f).fillMaxHeight(), BuiltinCard.MEDIA, stringResource(R.string.gallery_position)) {
            DeckSlider(share, stringResource(R.string.gallery_position)) { share = it }
        }
    }
}

/** The longest names of the rail, on buttons as high as eight of them are on a portrait and on a landscape screen. */
@Composable
private fun Rail() = Column(verticalArrangement = spacedBy(7.dp)) {
    for (height in listOf(121, 84)) Row(horizontalArrangement = spacedBy(7.dp)) {
        listOf(
            DeckIcon.ANDROID_AUTO to "Android Auto", DeckIcon.NOTIFICATIONS to stringResource(R.string.gallery_notifications),
            DeckIcon.SETTINGS to stringResource(R.string.gallery_settings), DeckIcon.MESSAGE to stringResource(R.string.gallery_messages),
            DeckIcon.RECIRCULATION to stringResource(R.string.gallery_recirculation), DeckIcon.CLOSE to stringResource(R.string.leave),
        ).forEach { (icon, name) -> RailButton(icon, name, Modifier.size(91.dp, height.dp), size = TextSize.LABEL) {} }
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
        val name = stringResource(R.string.label_temperature)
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
        TextLine(text, stringResource(R.string.search), Modifier.weight(1f), DeckIcon.SEARCH) { text = it }
    }
    for (back in listOf(null, {})) {
        val label = stringResource(R.string.gallery_app_label)
        AppHeader({ Glyph(DeckIcon.NAVIGATE) }, "Waze", label, Modifier.fillMaxWidth().height(56.dp), onBack = back) {}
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
        stringResource(R.string.video_title), stringResource(R.string.video_text),
        extra = { CheckRow(stringResource(R.string.video_check), silent) { silent = it } },
        actions = {
            val button = Modifier.weight(1f).fillMaxHeight()
            BigButton(stringResource(R.string.video_audio), button, main = true, onClick = onClose)
            BigButton(stringResource(R.string.video_keep), button, onClick = onClose)
        },
    )
}
