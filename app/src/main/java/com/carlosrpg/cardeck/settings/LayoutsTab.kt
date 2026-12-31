package com.carlosrpg.cardeck.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.editor.AppCardForm
import com.carlosrpg.cardeck.editor.editEvent
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Layout
import com.carlosrpg.cardeck.model.freeName
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.LayoutPicture
import com.carlosrpg.cardeck.shell.title
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DialogFrame
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.ListRow
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextLine
import com.carlosrpg.cardeck.theme.Tile
import kotlinx.coroutines.flow.StateFlow

/** Over the settings, until it is answered. */
internal sealed interface Ask {
    data class Rename(val layout: Layout) : Ask
    data class Delete(val layout: Layout) : Ask
    data object Restore : Ask

    /** The app card [id]; null: a new one. */
    data class AppForm(val id: String?) : Ask
}

/** The three layouts of the dock; below, all there are, one of which a tap puts in the chosen place. */
@Composable
internal fun LayoutsTab(state: DeckState, send: (DeckEvent) -> Unit, set: SetConfig, ask: (Ask) -> Unit) = Scrolled {
    val config = state.config
    val context = LocalContext.current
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
                    send(context.editEvent(config, i))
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
                IconButton(DeckIcon.EDIT, stringResource(R.string.layout_rename_of, name), button) { ask(Ask.Rename(layout)) }
                IconButton(DeckIcon.DELETE, stringResource(R.string.layout_delete_of, name), button) { ask(Ask.Delete(layout)) }
            }
        }
    }
    BigButton(stringResource(R.string.layout_new), Modifier.fillMaxWidth().height(72.dp), main = true, icon = DeckIcon.PLUS) {
        send(context.editEvent(config, slot, blank = true))
    }
    Title(R.string.layouts_app_cards)
    How(stringResource(R.string.layouts_app_cards_how))
    config.appCards.forEach { card ->
        ListRow(card.title(), detail = stringResource(R.string.layouts_app_count, card.apps.size), trailing = {
            Glyph(DeckIcon.CHEVRON_RIGHT)
        }) { ask(Ask.AppForm(card.id)) }
    }
    BigButton(stringResource(R.string.pick_new_app), Modifier.fillMaxWidth(), icon = DeckIcon.PLUS) { ask(Ask.AppForm(null)) }
    BigButton(stringResource(R.string.layouts_restore), Modifier.fillMaxWidth()) { ask(Ask.Restore) }
}

@Composable
internal fun AskOver(
    ask: Ask, state: DeckState, installed: StateFlow<List<InstalledApp>>, covered: Dp, send: (DeckEvent) -> Unit, set: SetConfig,
    close: () -> Unit,
) {
    when (ask) {
        is Ask.Rename -> Rename(ask.layout, close) { name -> set { rename(ask.layout.id, name) } }
        is Ask.Delete -> Sure(
            stringResource(R.string.layout_delete_title, ask.layout.title()), stringResource(R.string.layout_delete_text), R.string.delete,
            close,
        ) { set { delete(ask.layout.id) } }
        Ask.Restore -> Sure(
            stringResource(R.string.layouts_restore_title), stringResource(R.string.layouts_restore_text), R.string.restore, close,
        ) { set { restorePresets() } }
        is Ask.AppForm -> AppCardForm(
            state.config, ask.id, ask.id != null && state.config.isSpare(AppCardId(ask.id)), installed, covered, close, send,
        )
    }
}

@Composable
private fun Sure(title: String, text: String, yes: Int, close: () -> Unit, act: () -> Unit) = DialogFrame(title, text, actions = {
    val button = Modifier.weight(1f).fillMaxHeight()
    BigButton(stringResource(yes), button, main = true) {
        act()
        close()
    }
    BigButton(stringResource(R.string.cancel), button, onClick = close)
})

/** At the top, where the keyboard does not reach. */
@Composable
private fun Rename(layout: Layout, close: () -> Unit, save: (String) -> Unit) {
    var name by remember { mutableStateOf(layout.name.orEmpty()) }
    Box(
        Modifier.fillMaxSize().background(Color(0xAA000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
            .padding(Space.gap),
    ) {
        SheetFrame(stringResource(R.string.layout_rename), Modifier.fillMaxWidth(), onClose = close, action = {
            BigButton(stringResource(R.string.save), main = true, enabled = name.isNotBlank()) {
                save(name)
                close()
            }
        }) { TextLine(name, stringResource(R.string.form_name), Modifier.fillMaxWidth(), DeckIcon.EDIT) { name = it } }
    }
}
