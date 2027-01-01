package com.carlosrpg.cardeck.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.editor.AppCardForm
import com.carlosrpg.cardeck.messages.MessagesInMotion
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.model.ThemeMode
import com.carlosrpg.cardeck.shell.AppTile
import com.carlosrpg.cardeck.shell.Commands
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.Permissions
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Flag
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.isDark
import com.carlosrpg.cardeck.theme.palette
import com.carlosrpg.cardeck.trip.TripPriceLines
import com.carlosrpg.cardeck.trip.TripPrices
import com.carlosrpg.cardeck.update.UpdateDot
import com.carlosrpg.cardeck.update.UpdatePanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The names are the page's [DeckState.detail]. */
enum class SettingsTab(@param:StringRes val title: Int) {
    LAYOUTS(R.string.open_layouts), THEME(R.string.settings_theme), RAIL(R.string.settings_rail_tab), VIDEO(R.string.app_card_video),
    CAR(R.string.settings_car), PERMISSIONS(R.string.settings_permissions), ABOUT(R.string.settings_about),
}

internal fun interface SetConfig {
    operator fun invoke(change: DeckConfig.() -> DeckConfig)
}

/** Everything that can be set. [covered]: by the keyboard. The gallery runs it too, on a state of its own. */
@Composable
internal fun SettingsPage(
    state: DeckState, installed: StateFlow<List<InstalledApp>>, covered: Dp, send: (DeckEvent) -> Unit, say: (String) -> Unit,
    openLab: () -> Unit, leave: () -> Unit, disable: () -> Unit,
) = Box(Modifier.fillMaxSize()) {
    val config = state.config
    val set = SetConfig { change -> send(DeckEvent.Configure { it.change() }) }
    val tab = SettingsTab.entries.find { it.name == state.detail } ?: SettingsTab.LAYOUTS
    val choose = { to: SettingsTab -> send(DeckEvent.Open(Page.SETTINGS, to.name)) }
    SheetFrame(stringResource(R.string.rail_settings), Modifier.fillMaxSize(), { send(DeckEvent.Back) }) {
        val body = @Composable { modifier: Modifier ->
            Box(modifier) {
                // Each from its own beginning.
                key(tab) {
                    when (tab) {
                        SettingsTab.LAYOUTS -> LayoutsTab(state, send, set, say)
                        SettingsTab.THEME -> Scrolled { Looks(config, set) }
                        SettingsTab.RAIL -> RailTab(config, installed, covered, send, set)
                        SettingsTab.VIDEO -> VideoTab(config, installed, covered, set)
                        // The lines of the prices go up with the keyboard.
                        SettingsTab.CAR -> Box(Modifier.padding(bottom = covered)) { Scrolled { CarTab(config, set) } }
                        SettingsTab.PERMISSIONS -> Scrolled { PermissionList() }
                        SettingsTab.ABOUT -> Scrolled { About(config, set, send, openLab, leave, disable) }
                    }
                }
            }
        }
        if (state.grid == Grid.PORTRAIT) {
            val names = SettingsTab.entries.map { stringResource(it.title) }
            Column(verticalArrangement = spacedBy(6.dp)) {
                Segments(names.take(ROW), tab.ordinal, alike = names) { choose(SettingsTab.entries[it]) }
                Segments(
                    names.drop(ROW), tab.ordinal - ROW, alike = names,
                    mark = {
                        val about = SettingsTab.ABOUT
                        if (it + ROW == about.ordinal && tab != about) UpdateDot(Modifier.align(Alignment.TopEnd).padding(top = 6.dp))
                    },
                ) { choose(SettingsTab.entries[it + ROW]) }
            }
            body(Modifier.weight(1f).fillMaxWidth())
        } else {
            Row(Modifier.weight(1f), spacedBy(20.dp)) {
                val tabs = @Composable { Tabs(tab, choose) }
                if (config.driverSide == DriverSide.LEFT) tabs()
                body(Modifier.weight(1f).fillMaxHeight())
                if (config.driverSide == DriverSide.RIGHT) tabs()
            }
        }
    }
    AppCardForm(state, installed, covered, send)
    state.ask?.let { AskOver(it, state.leaving != null, set, send) }
}

/** Of the seven tabs, how many are in the first of two rows. */
private const val ROW = 4

@Composable
private fun Tabs(tab: SettingsTab, choose: (SettingsTab) -> Unit) =
    Column(Modifier.width(196.dp).fillMaxHeight(), spacedBy(8.dp)) {
        SettingsTab.entries.forEach {
            Box(Modifier.weight(1f, fill = false).heightIn(max = 72.dp)) {
                BigButton(stringResource(it.title), Modifier.fillMaxSize(), main = it == tab) { choose(it) }
                if (it == SettingsTab.ABOUT && it != tab) UpdateDot(Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
        }
    }

@Composable
internal fun Scrolled(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), spacedBy(Space.gap), content = content)

@Composable
internal fun Title(text: Int) = Words(
    stringResource(text), Modifier.padding(top = 10.dp).semantics { heading() }, size = 22, bold = true, color = DeckTheme.colors.muted,
)

/** What a part of the settings is for. */
@Composable
internal fun How(text: String) = Words(text, color = DeckTheme.colors.muted)

@Composable
internal fun Looks(config: DeckConfig, set: SetConfig) {
    Segments(listOf(R.string.mode_dark, R.string.mode_light, R.string.mode_auto).map { stringResource(it) }, config.mode.ordinal) {
        set { copy(mode = ThemeMode.entries[it]) }
    }
    Skin.entries.chunked(3).forEach { row ->
        Row(horizontalArrangement = spacedBy(Space.gap)) {
            row.forEach { skin ->
                Tile(stringResource(skin.label), Modifier.weight(1f), skin == config.skin, onClick = { set { copy(skin = skin) } }) {
                    Swatch(skin, config.mode.isDark())
                }
            }
        }
    }
}

@Composable
internal fun DriversSide(config: DeckConfig, set: SetConfig) {
    Title(R.string.settings_driver)
    How(stringResource(R.string.settings_driver_how))
    Segments(listOf(R.string.driver_left, R.string.driver_right).map { stringResource(it) }, config.driverSide.ordinal) {
        set { copy(driverSide = DriverSide.entries[it]) }
    }
}

@Composable
private fun CarTab(config: DeckConfig, set: SetConfig) {
    DriversSide(config, set)
    ToggleRow(stringResource(R.string.settings_start), config.startWithCar, filled = true) { set { copy(startWithCar = it) } }
    ToggleRow(stringResource(R.string.settings_home), config.answerHome, filled = true) { set { copy(answerHome = it) } }
    ToggleRow(stringResource(R.string.settings_cover), config.coverBars, filled = true) { set { copy(coverBars = it) } }
    MessagesInMotion(LocalContext.current.deck.car, config.messagesInMotion) { set { copy(messagesInMotion = it) } }
    How(stringResource(R.string.messages_in_motion_how))
    Title(R.string.trips_prices)
    How(stringResource(R.string.trips_prices_how))
    TripPriceLines(TripPrices(config.litrePrice, config.kwhPrice)) { set { copy(litrePrice = it.litre, kwhPrice = it.kwh) } }
}

@Composable
private fun VideoTab(config: DeckConfig, installed: StateFlow<List<InstalledApp>>, covered: Dp, set: SetConfig) {
    val apps by installed.collectAsStateWithLifecycle()
    // Only when the page opens: an app must not jump away from the finger that has just marked it.
    val order = remember(apps) { apps.sortedByDescending { config.isVideoApp(it.packageName) } }
    AppGrid(order, covered, {
        ToggleRow(stringResource(R.string.settings_video), config.videoWarning, filled = true) { set { copy(videoWarning = it) } }
        Title(R.string.settings_video_apps)
        How(stringResource(R.string.settings_video_how))
    }) { app ->
        val video = config.isVideoApp(app.packageName)
        val badge = @Composable { Glyph(DeckIcon.CHECK, size = 20) }
        AppTile(app, Modifier.height(APP), video, badge.takeIf { video }) { set { setVideo(app.packageName, !video) } }
    }
}

internal val APP = 154.dp

/** [head] over the installed [apps], which can be many. */
@Composable
internal fun AppGrid(
    apps: List<InstalledApp>, covered: Dp, head: @Composable ColumnScope.() -> Unit, tile: @Composable (InstalledApp) -> Unit,
) = LazyVerticalGrid(
    GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = covered),
    verticalArrangement = spacedBy(Space.gap), horizontalArrangement = spacedBy(Space.gap),
) {
    item("head", { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = spacedBy(Space.gap), content = head) }
    items(apps, { it.packageName }) { tile(it) }
}

/** What each permission is for, whether it is there, and what to type while it is not. */
@Composable
internal fun PermissionList() {
    val lacking = rememberLacking()
    val context = LocalContext.current
    How(stringResource(if (lacking.isEmpty()) R.string.settings_permissions_all else R.string.settings_permissions_how))
    Permissions.useful(context).forEach { what ->
        val there = what !in lacking
        val colors = DeckTheme.colors
        Column(Modifier.fillMaxWidth().background(colors.button, DeckTheme.style.tile).padding(18.dp), spacedBy(12.dp)) {
            Row(horizontalArrangement = spacedBy(Space.gap), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(stringResource(what.title), size = 20, bold = true)
                    Words(stringResource(what.gives), color = colors.muted)
                }
                Flag(there, text = stringResource(if (there) R.string.permission_there else R.string.permission_missing))
            }
            if (!there) Commands(what, title = false)
        }
    }
}

/** Looked at while the page is open: they are given from a computer. */
@Composable
private fun rememberLacking(): List<Permissions> {
    val context = LocalContext.current
    return produceState(remember { Permissions.lacking(context) }) {
        while (true) {
            delay(1_000)
            value = Permissions.lacking(context)
        }
    }.value
}

@Composable
private fun About(
    config: DeckConfig, set: SetConfig, send: (DeckEvent) -> Unit, openLab: () -> Unit, leave: () -> Unit, disable: () -> Unit,
) {
    Words(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), size = 24, bold = true)
    val updater = LocalContext.current.deck.updater
    val update by updater.state.collectAsStateWithLifecycle()
    // The simulated build has another key: no published version installs over it.
    UpdatePanel(update, updater::install, if (BuildConfig.USE_MOCK) null else updater::search)
    ToggleRow(stringResource(R.string.update_auto), config.autoUpdate, filled = true) { set { copy(autoUpdate = it) } }
    How(stringResource(R.string.update_auto_how))
    if (BuildConfig.USE_MOCK) How(stringResource(R.string.about_mock))
    val button = Modifier.fillMaxWidth().height(72.dp)
    BigButton(stringResource(R.string.about_welcome), button) { send(DeckEvent.Open(Page.WELCOME, null)) }
    BigButton(stringResource(R.string.lab_title), button, onClick = openLab)
    BigButton(stringResource(R.string.leave), button, onClick = leave)
    How(stringResource(R.string.leave_how))
    BigButton(stringResource(R.string.off), button, onClick = disable)
    How(stringResource(R.string.off_what))
}

/** A skin's background with a card and its two accents. */
@Composable
private fun Swatch(skin: Skin, dark: Boolean) {
    val colors = palette(skin, dark).base
    val shape = DeckTheme.style.tile
    Row(Modifier.fillMaxWidth().height(96.dp).background(colors.background, shape).padding(10.dp), spacedBy(6.dp)) {
        Spacer(Modifier.weight(2f).fillMaxHeight().background(colors.solid, shape))
        Column(Modifier.weight(1f), spacedBy(6.dp)) {
            Spacer(Modifier.weight(1f).fillMaxWidth().background(colors.accent, shape))
            Spacer(Modifier.weight(1f).fillMaxWidth().background(colors.accent2, shape))
        }
    }
}

private val Skin.label
    get() = when (this) {
        Skin.AURORA -> R.string.skin_aurora
        Skin.CHRONO -> R.string.skin_chrono
        Skin.HORIZON -> R.string.skin_horizon
        Skin.TRAIL -> R.string.skin_trail
        Skin.MATRIX -> R.string.skin_matrix
        Skin.BLOCKS -> R.string.skin_blocks
    }
