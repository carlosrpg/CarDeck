package com.carlosrpg.cardeck.editor

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.shell.AppTile
import com.carlosrpg.cardeck.shell.Ask
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.title
import com.carlosrpg.cardeck.shell.toggled
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.DialogFrame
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
internal fun CardPicker(
    state: DeckState, editor: Editor, actions: CardActions, edit: ((Editor) -> Editor) -> Unit, send: (DeckEvent) -> Unit,
) {
    var group by remember { mutableIntStateOf(0) }
    val draft = editor.draft
    val all: List<CardId> = if (Group.entries[group] == Group.APPS) state.config.appCards.map { AppCardId(it.id) }
        else BuiltinCard.entries.filter { it.group == Group.entries[group] }
    val cards = all.filter { it !in draft.cards }
    SheetFrame(stringResource(R.string.pick_title), Modifier.fillMaxSize(), onClose = { send(DeckEvent.Back) }) {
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
                    send(DeckEvent.OpenForm(null, ""))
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

/** The form of the state, if one is open, with its questions. The first app is the one that the card opens with. */
@Composable
internal fun AppCardForm(state: DeckState, installed: StateFlow<List<InstalledApp>>, covered: Dp, send: (DeckEvent) -> Unit) {
    val form = state.form ?: return
    val old = form.id?.let { state.config.appCard(AppCardId(it)) }
    val title = old?.title()
    // The state follows, but a field that waits for it would lose letters.
    var name by remember(form.id) { mutableStateOf(form.name) }
    val there by installed.collectAsStateWithLifecycle()
    // One that is not installed counts too, so it is seen and can be taken out, and put back.
    val gone = remember(there, form.id) { form.apps.filter { app -> there.none { it.packageName == app } } }
    SheetFrame(stringResource(R.string.app_card), Modifier.fillMaxSize(), onClose = { send(DeckEvent.Back) }, action = {
        val card = old?.let { AppCardId(it.id) }
        if (card != null && state.config.isSpare(card) && state.editor?.uses(card) != true) {
            BigButton(stringResource(R.string.delete)) { send(DeckEvent.Question(Ask.DeleteCard(card))) }
        }
        // At the top, where the keyboard never is.
        val save = stringResource(if (form.id == null) R.string.form_create else R.string.save)
        BigButton(save, main = true, enabled = form.apps.isNotEmpty()) {
            // A name that was only the usual one stays that, in any language.
            send(DeckEvent.SaveAppCard(form.id, if (old?.name == null && name == title) "" else name, form.apps))
        }
    }) {
        TextLine(name, stringResource(R.string.form_name), Modifier.fillMaxWidth(), DeckIcon.RENAME) {
            name = it
            send(DeckEvent.Fill(it, form.apps))
        }
        Words(stringResource(if (form.apps.isEmpty()) R.string.form_no_apps else R.string.form_apps), color = DeckTheme.colors.muted)
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = covered),
            verticalArrangement = spacedBy(Space.gap), horizontalArrangement = spacedBy(Space.gap),
        ) {
            val missing = gone.map { InstalledApp(it, it.substringAfterLast('.'), null, false) }
            items(missing + there, { it.packageName }) { app ->
                val at = form.apps.indexOf(app.packageName)
                val badge = @Composable { Words("${at + 1}", bold = true) }
                val shown = if (app.packageName !in gone) app else {
                    InstalledApp(app.packageName, stringResource(R.string.form_app_missing, app.name), null, false)
                }
                AppTile(
                    shown, Modifier.height(154.dp).alpha(if (app.packageName in gone) .5f else 1f), at >= 0, badge.takeIf { at >= 0 },
                ) { send(DeckEvent.Fill(name, form.apps.toggled(app.packageName))) }
            }
        }
    }
    val ask = state.ask
    if (ask is Ask.DeleteCard) {
        Sure(
            stringResource(R.string.layout_delete_title, title.orEmpty()), stringResource(R.string.form_delete_text), R.string.delete,
            { send(DeckEvent.Question(null)) },
        ) { send(DeckEvent.DeleteAppCard(ask.card)) }
    }
    if (state.leaving != null && form.isChanged) {
        Sure(
            stringResource(R.string.form_drop_title), stringResource(R.string.edit_leave_text), R.string.edit_discard,
            { send(DeckEvent.Stay) }, R.string.edit_go_on,
        ) { send(DeckEvent.DropForm) }
    }
}

/** Before something is lost: [yes] does [act]. The highlighted answer is always [no], which loses nothing. */
@Composable
internal fun Sure(
    title: String, text: String, yes: Int, close: () -> Unit, no: Int = R.string.cancel, act: () -> Unit,
) = DialogFrame(title, text, actions = {
    val button = Modifier.weight(1f).fillMaxHeight()
    BigButton(stringResource(no), button, main = true, onClick = close)
    BigButton(stringResource(yes), button, onClick = act)
})
