package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.search
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.Cards
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Heading
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.ListRow
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextLine
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import kotlinx.coroutines.delay

/** The search and the place in the list, for the next time the page is opened. */
class AppsPlace {
    var query by mutableStateOf("")
        private set
    var grid by mutableStateOf(LazyGridState())
        private set

    fun search(text: String) {
        query = text
        // Another list, from its start.
        grid = LazyGridState()
    }
}

/** Every app that can be opened, the favourites first. With the star on, a tap puts an app among them or takes it out. */
@Composable
internal fun AppsPage(service: DeckService, state: DeckState) {
    val all by service.deck.apps.installed.collectAsStateWithLifecycle()
    val screen by DeckAccessibilityService.screen.collectAsStateWithLifecycle()
    val place = service.appsPlace
    val query = place.query
    val starring = state.page == Page.FAVOURITES
    val favourites = state.config.favourites
    // While the star is on nothing moves, or a second tap would be on another app.
    val first = if (starring) remember { favourites } else favourites
    val found = remember(all, query, first) { search(all, query, first, { it.name }, { it.packageName }) }
    // The keyboard is over the end of the list.
    val covered = screen?.keyboard?.let { service.frame.centre.bottom - it.top } ?: 0
    val hidden = with(LocalDensity.current) { covered.coerceAtLeast(0).toDp() }
    SheetFrame(stringResource(R.string.apps_title), Modifier.fillMaxSize(), action = {
        IconButton(DeckIcon.STAR, stringResource(R.string.apps_choose_favourites), main = starring) {
            service.controller.send(DeckEvent.Toggle(if (starring) Page.APPS else Page.FAVOURITES))
        }
        if (query.isNotEmpty()) IconButton(DeckIcon.CLOSE, stringResource(R.string.search_clear)) { place.search("") }
        TextLine(query, stringResource(R.string.search), Modifier.width(320.dp), DeckIcon.SEARCH, place::search)
    }) {
        if (starring) Words(stringResource(R.string.apps_favourites_how), color = DeckTheme.colors.muted)
        if (found.isEmpty() && all.isNotEmpty()) Words(stringResource(R.string.apps_none), size = 20, color = DeckTheme.colors.muted)
        LazyVerticalGrid(
            GridCells.Adaptive(170.dp), Modifier.fillMaxSize(), place.grid,
            contentPadding = PaddingValues(bottom = hidden), verticalArrangement = spacedBy(Space.gap),
            horizontalArrangement = spacedBy(Space.gap),
        ) {
            items(found, { it.packageName }) { app ->
                val starred = app.packageName in favourites
                Column(
                    Modifier.fillMaxWidth().height(if (state.grid == Grid.PORTRAIT) 154.dp else 170.dp)
                        .press(DeckTheme.style.tile, Color.Transparent, selected = starred.takeIf { starring }) {
                            if (starring) {
                                service.controller.send(DeckEvent.Configure { c ->
                                    c.copy(favourites = if (starred) c.favourites - app.packageName else c.favourites + app.packageName)
                                })
                            } else {
                                service.openApp(app.packageName)
                            }
                        }
                        .padding(top = 8.dp),
                    spacedBy(8.dp), Alignment.CenterHorizontally,
                ) {
                    Box {
                        AppIcon(app.packageName, 88)
                        if (starred) Badge(Modifier.align(Alignment.TopEnd))
                    }
                    Words(app.name, size = 17, bold = true, align = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun Badge(modifier: Modifier) =
    Box(modifier.size(30.dp).background(DeckTheme.colors.accent, DeckTheme.style.tile), Alignment.Center) {
        Glyph(DeckIcon.STAR, size = 20, color = DeckTheme.colors.onAccent)
    }

/** The three layouts of the dock, and the apps that are open, to go to one or close it. */
@Composable
internal fun OpenAppsPage(service: DeckService, state: DeckState) {
    val config = state.config
    val portrait = state.grid == Grid.PORTRAIT
    // Android tells nobody that a task has come or gone.
    val lifecycle = LocalLifecycleOwner.current
    val open by produceState<List<String>?>(null, state.closed) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = service.openApps()
                delay(1_500)
            }
        }
    }
    val closing by service.closing.collectAsStateWithLifecycle()
    SheetFrame(stringResource(R.string.open_layouts), Modifier.fillMaxSize()) {
        Row(horizontalArrangement = spacedBy(14.dp)) {
            config.active.forEachIndexed { i, id ->
                val layout = config.layout(id) ?: return@forEachIndexed
                Tile(layout.title(), Modifier.weight(1f), i == config.selected && state.centre == null, onClick = {
                    service.controller.send(DeckEvent.ShowLayout(i))
                }) {
                    LayoutPicture(
                        config.cards(layout, state.grid), state.grid,
                        if (portrait) Modifier.size(178.dp, 232.dp) else Modifier.fillMaxWidth().height(180.dp),
                    )
                }
            }
        }
        val apps = open ?: return@SheetFrame
        Row(Modifier.fillMaxWidth(), spacedBy(Space.gap), Alignment.CenterVertically) {
            Heading(stringResource(R.string.open_apps), Modifier.weight(1f))
            if (apps.isNotEmpty()) BigButton(stringResource(R.string.open_close_all)) { service.close(apps.toSet()) }
        }
        if (apps.isEmpty()) Words(stringResource(R.string.open_none), size = 20, color = DeckTheme.colors.muted)
        LazyVerticalGrid(
            GridCells.Adaptive(300.dp), Modifier.weight(1f), verticalArrangement = spacedBy(Space.gap),
            horizontalArrangement = spacedBy(Space.gap),
        ) {
            items(apps, { it }) { app ->
                val name = appName(app)
                Box {
                    ListRow(
                        name, Modifier.height(116.dp),
                        detail = stringResource(if (app in state.windows) R.string.open_on_screen else R.string.open_background),
                        selected = true.takeIf { state.centre == app }, leading = { AppIcon(app, 72) },
                        trailing = { Spacer(Modifier.width(60.dp)) },
                    ) { service.openApp(app) }
                    IconButton(
                        DeckIcon.CLOSE, stringResource(R.string.open_close, name),
                        Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(64.dp),
                        enabled = app !in closing, fill = Color.Transparent,
                    ) { service.close(setOf(app)) }
                }
            }
        }
    }
}

/** A layout in small: the app cards in the accent, the others in grey. */
@Composable
fun LayoutPicture(cards: Cards, grid: Grid, modifier: Modifier = Modifier) {
    val colors = DeckTheme.colors
    Spacer(modifier.clip(DeckTheme.style.flag).drawBehind {
        val area = PxRect(0, 0, size.width.toInt(), size.height.toInt())
        cards.forEach { (id, cell) ->
            val at = grid.toPx(cell, area, 4.dp.roundToPx())
            drawRoundRect(
                if (id is AppCardId) colors.accent else colors.track, Offset(at.left.toFloat(), at.top.toFloat()),
                Size(at.width.toFloat(), at.height.toFloat()), CornerRadius(3.dp.toPx()),
            )
        }
    })
}
