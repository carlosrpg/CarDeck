package com.carlosrpg.cardeck.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.editor.Sure
import com.carlosrpg.cardeck.editor.editEvent
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Layout
import com.carlosrpg.cardeck.model.freeName
import com.carlosrpg.cardeck.shell.Ask
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.LayoutPicture
import com.carlosrpg.cardeck.shell.title
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.ListRow
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextLine
import com.carlosrpg.cardeck.theme.Tile

/** The three layouts of the dock; below, all there are, one of which a tap puts in the chosen place. */
@Composable
internal fun LayoutsTab(state: DeckState, send: (DeckEvent) -> Unit, set: SetConfig, say: (String) -> Unit) = Scrolled {
    val config = state.config
    val context = LocalContext.current
    val ask = { what: Ask -> send(DeckEvent.Question(what)) }
    val moving = stringResource(R.string.edit_moving)
    val edit = { place: Int, blank: Boolean -> if (state.moving) say(moving) else send(context.editEvent(config, place, blank)) }
    var slot by rememberSaveable { mutableIntStateOf(config.selected) }
    How(stringResource(R.string.layouts_how))
    Row(horizontalArrangement = spacedBy(Space.gap)) {
        config.active.forEachIndexed { i, id ->
            val layout = config.layout(id) ?: return@forEachIndexed
            Column(Modifier.weight(1f), spacedBy(8.dp)) {
                Tile("${i + 1}. ${layout.title()}", Modifier.fillMaxWidth(), i == slot, onClick = { slot = i }) {
                    LayoutPicture(
                        config.cards(layout, state.grid), state.grid,
                        if (state.grid == Grid.PORTRAIT) Modifier.size(150.dp, 196.dp) else Modifier.size(180.dp, 122.dp),
                    )
                }
                BigButton(stringResource(R.string.layout_edit), Modifier.fillMaxWidth(), icon = DeckIcon.EDIT) {
                    edit(i, false)
                }
            }
        }
    }
    Title(R.string.layouts_all)
    How(stringResource(R.string.layouts_all_how, slot + 1))
    config.allLayouts.forEach { layout ->
        val name = layout.title()
        val mine = layout in config.layouts
        val at = config.active.indexOf(layout.id)
        val kind = stringResource(if (mine) R.string.layout_of_mine else R.string.layout_ready)
        val copyName = stringResource(R.string.layout_copy, name)
        // The buttons are beside the row and not in it: they are no part of what a tap on it does.
        Row(horizontalArrangement = spacedBy(8.dp)) {
            ListRow(
                name, Modifier.weight(1f).height(84.dp), if (at < 0) kind else stringResource(R.string.layout_in_place, kind, at + 1),
                selected = at == slot,
                leading = {
                    LayoutPicture(
                        config.cards(layout, state.grid), state.grid,
                        if (state.grid == Grid.PORTRAIT) Modifier.size(46.dp, 62.dp) else Modifier.size(80.dp, 54.dp),
                    )
                },
            ) { set { assign(slot, layout.id) } }
            val button = Modifier.size(64.dp, 84.dp)
            IconButton(DeckIcon.COPY, stringResource(R.string.layout_duplicate, name), button) {
                set { duplicate(layout.id, freeName(copyName, layouts.map { it.name })) }
            }
            if (mine) {
                IconButton(DeckIcon.EDIT, stringResource(R.string.layout_edit_of, name), button) {
                    if (state.moving) say(moving) else send(DeckEvent.EditOwn(layout.id))
                }
                IconButton(DeckIcon.RENAME, stringResource(R.string.layout_rename_of, name), button) { ask(Ask.Rename(layout)) }
                IconButton(DeckIcon.DELETE, stringResource(R.string.layout_delete_of, name), button) { ask(Ask.Delete(layout)) }
            }
        }
    }
    BigButton(stringResource(R.string.layout_new), Modifier.fillMaxWidth().height(72.dp), main = true, icon = DeckIcon.PLUS) {
        edit(slot, true)
    }
    Title(R.string.layouts_app_cards)
    How(stringResource(R.string.layouts_app_cards_how))
    config.appCards.forEach { card ->
        val name = card.title()
        ListRow(name, detail = stringResource(R.string.layouts_app_count, card.apps.size), trailing = {
            Glyph(DeckIcon.CHEVRON_RIGHT)
        }) { send(DeckEvent.OpenForm(card.id, name)) }
    }
    BigButton(stringResource(R.string.pick_new_app), Modifier.fillMaxWidth(), icon = DeckIcon.PLUS) {
        send(DeckEvent.OpenForm(null, ""))
    }
    BigButton(stringResource(R.string.layouts_restore), Modifier.fillMaxWidth()) { ask(Ask.Restore) }
}

@Composable
internal fun AskOver(ask: Ask, leaving: Boolean, set: SetConfig, send: (DeckEvent) -> Unit) {
    val close = { send(DeckEvent.Question(null)) }
    when (ask) {
        is Ask.Rename -> {
            Rename(ask, send) {
                set { rename(ask.layout.id, ask.name) }
                close()
            }
            if (leaving && ask.isChanged) Sure(
                stringResource(R.string.form_drop_title), stringResource(R.string.edit_leave_text), R.string.edit_discard,
                { send(DeckEvent.Stay) }, R.string.edit_go_on,
            ) { send(DeckEvent.DropForm) }
        }
        is Ask.Delete -> Sure(
            stringResource(R.string.layout_delete_title, ask.layout.title()), stringResource(R.string.layout_delete_text), R.string.delete,
            close,
        ) {
            set { delete(ask.layout.id) }
            close()
        }
        Ask.Restore -> Sure(
            stringResource(R.string.layouts_restore_title), stringResource(R.string.layouts_restore_text), R.string.restore,
            close,
        ) {
            set { restorePresets() }
            close()
        }
        // The form and the page of the trips ask theirs.
        else -> Unit
    }
}

/** At the top, where the keyboard does not reach. */
@Composable
private fun Rename(ask: Ask.Rename, send: (DeckEvent) -> Unit, save: () -> Unit) {
    // The state follows, but a field that waits for it would lose letters.
    var name by remember(ask.layout.id) { mutableStateOf(ask.name) }
    Box(
        Modifier.fillMaxSize().background(Color(0xAA000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .padding(Space.gap),
    ) {
        SheetFrame(stringResource(R.string.layout_rename), Modifier.fillMaxWidth(), onClose = { send(DeckEvent.Back) }, action = {
            BigButton(stringResource(R.string.save), main = true, enabled = ask.name.isNotBlank(), onClick = save)
        }) { TextLine(name, stringResource(R.string.layout_name), Modifier.fillMaxWidth(), DeckIcon.RENAME) {
                name = it
                send(DeckEvent.Question(ask.copy(name = it)))
            }
        }
    }
}
