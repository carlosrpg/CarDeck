package com.carlosrpg.cardeck.editor

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CardId
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.shell.AppTile
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.title
import com.carlosrpg.cardeck.shell.toggled
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextLine
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.Words
import kotlinx.coroutines.flow.StateFlow

private enum class Group(val title: Int) {
    CAR(R.string.pick_car), DAY(R.string.pick_day), APPS(R.string.pick_apps)
}

private val BuiltinCard.group
    get() = when (this) {
        BuiltinCard.CLIMATE, BuiltinCard.CAR_MODE, BuiltinCard.AUTONOMY, BuiltinCard.ASSIST, BuiltinCard.TYRES, BuiltinCard.CONSUMPTION,
        BuiltinCard.TRIPS -> Group.CAR
        BuiltinCard.MEDIA, BuiltinCard.NAVIGATION, BuiltinCard.WEATHER, BuiltinCard.NOTIFICATIONS, BuiltinCard.MESSAGES,
        BuiltinCard.CLOCK, BuiltinCard.FAVOURITES -> Group.DAY
    }

/** The cards that the layout does not have, each as it would be in the space that is left. */
@Composable
internal fun CardPicker(state: DeckState, editor: Editor, actions: CardActions, edit: ((Editor) -> Editor) -> Unit) {
    var group by remember { mutableIntStateOf(0) }
    val draft = editor.draft
    val all: List<CardId> = if (Group.entries[group] == Group.APPS) state.config.appCards.map { AppCardId(it.id) }
        else BuiltinCard.entries.filter { it.group == Group.entries[group] }
    val cards = all.filter { it !in draft.cards }
    SheetFrame(stringResource(R.string.pick_title), Modifier.fillMaxSize(), onClose = { edit { it.copy(panel = null) } }) {
        Segments(Group.entries.map { stringResource(it.title) }, group) { group = it }
        if (cards.isEmpty()) Words(stringResource(R.string.pick_none), size = 20, color = DeckTheme.colors.muted)
        else if (cards.none { draft.spotFor(it) != null }) {
            Words(stringResource(R.string.pick_full), size = 20, color = DeckTheme.colors.warning)
        }
        LazyVerticalGrid(
            GridCells.Fixed(if (state.grid == Grid.PORTRAIT) 2 else 3), Modifier.fillMaxSize(), verticalArrangement = spacedBy(Space.gap),
            horizontalArrangement = spacedBy(Space.gap),
        ) {
            if (Group.entries[group] == Group.APPS) item("new") {
                Tile(stringResource(R.string.pick_new_app), Modifier.height(TILE), onClick = {
                    edit { it.copy(panel = Panel.AppForm(null)) }
                }) { Glyph(DeckIcon.PLUS, size = 64, color = DeckTheme.colors.accentText) }
            }
            items(cards, { it.key }) { id ->
                val spot = draft.spotFor(id)
                val name = id.title(state.config)
                val text = if (spot == null) stringResource(R.string.pick_no_space, name) else name
                Tile(text, Modifier.height(TILE), onClick = { edit { it.add(id) } }) {
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().height(TILE - 70.dp).alpha(if (spot == null) .4f else 1f), Alignment.Center,
                    ) {
                        val cells = spot?.let { CellSize(it.cols, it.rows) } ?: id.sizes(draft.grid).last()
                        val size = draft.grid.place(cells)
                        val scale = minOf(1f, maxWidth / size.width, maxHeight / size.height)
                        CardPicture(id, cells, size, state.config, actions, scale)
                    }
                }
            }
        }
    }
}

private val TILE = 270.dp

/** The name and the apps of an app card; [id] null: a new one. [spare]: it can be deleted. The first app is the one it opens with. */
@Composable
internal fun AppCardForm(
    config: DeckConfig, id: String?, spare: Boolean, apps: StateFlow<List<InstalledApp>>, covered: Dp, close: () -> Unit,
    send: (DeckEvent) -> Unit,
) {
    val old = id?.let { config.appCard(AppCardId(it)) }
    val title = old?.title().orEmpty()
    var name by remember(id) { mutableStateOf(old?.name ?: title) }
    var chosen by remember(id) { mutableStateOf(old?.apps.orEmpty()) }
    val installed by apps.collectAsStateWithLifecycle()
    SheetFrame(stringResource(R.string.app_card), Modifier.fillMaxSize(), onClose = close, action = {
        if (old != null && spare) BigButton(stringResource(R.string.delete)) {
            close()
            send(DeckEvent.Configure { it.deleteAppCard(AppCardId(old.id)) })
        }
        // At the top, where the keyboard never is.
        BigButton(stringResource(if (id == null) R.string.form_create else R.string.save), main = true, enabled = chosen.isNotEmpty()) {
            // A name that was only the usual one stays that, in any language.
            send(DeckEvent.SaveAppCard(id, if (old?.name == null && name == title) "" else name, chosen))
            close()
        }
    }) {
        TextLine(name, stringResource(R.string.form_name), Modifier.fillMaxWidth(), DeckIcon.EDIT) { name = it }
        Words(stringResource(if (chosen.isEmpty()) R.string.form_no_apps else R.string.form_apps), color = DeckTheme.colors.muted)
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = covered),
            verticalArrangement = spacedBy(Space.gap), horizontalArrangement = spacedBy(Space.gap),
        ) {
            items(installed, { it.packageName }) { app ->
                val at = chosen.indexOf(app.packageName)
                val badge = @Composable { Words("${at + 1}", bold = true) }
                AppTile(app, Modifier.height(154.dp), at >= 0, badge.takeIf { at >= 0 }) { chosen = chosen.toggled(app.packageName) }
            }
        }
    }
}
