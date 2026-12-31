package com.carlosrpg.cardeck.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.cards.AppPicture
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.NoAlerts
import com.carlosrpg.cardeck.cards.text
import com.carlosrpg.cardeck.cards.whenText
import com.carlosrpg.cardeck.editor.Sure
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.shell.Ask
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press

/** Every notification under its app. A tap on one opens the app; open, the page marks all as seen. */
@Composable
internal fun AlertsPage(actions: CardActions, ask: Ask?, send: (DeckEvent) -> Unit) = Box(Modifier.fillMaxSize()) {
    val state by actions.alerts.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.all) { actions.alerts.look() }
    SheetFrame(stringResource(R.string.card_notifications), Modifier.fillMaxSize(), actions::goBack, action = {
        val shown = state.all.map { it.key }.toSet()
        if (shown.isNotEmpty()) BigButton(stringResource(R.string.alerts_clear)) { send(DeckEvent.Question(Ask.ClearAlerts(shown))) }
    }) {
        if (state.all.isEmpty()) return@SheetFrame NoAlerts(actions, state)
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = spacedBy(Space.gap)) {
            state.byApp.forEach { group ->
                val first = group.first()
                item(first.app) {
                    Row(Modifier.padding(top = 6.dp), spacedBy(10.dp), Alignment.CenterVertically) {
                        AppPicture(actions, first.app, first.appName, 34.dp)
                        Words(first.appName, size = 20, bold = true, maxLines = 1)
                    }
                }
                items(group, { it.key }) { One(it, actions) }
            }
        }
    }
    if (ask is Ask.ClearAlerts) Sure(
        stringResource(R.string.alerts_clear_title), stringResource(R.string.alerts_clear_text), R.string.alerts_clear,
        { send(DeckEvent.Question(null)) },
    ) {
        actions.alerts.dismiss(ask.keys)
        send(DeckEvent.Question(null))
    }
}

/** Opens the app of [alert], then what it points to. Null: there is nothing to open, as for the system's own. */
@Composable
internal fun CardActions.opening(alert: Alert): (() -> Unit)? {
    val installed by apps.collectAsStateWithLifecycle()
    if (installed.none { it.packageName == alert.app }) return null
    return {
        openApp(alert.app)
        alerts.open(alert)
    }
}

@Composable
private fun One(alert: Alert, actions: CardActions) {
    val shape = DeckTheme.style.tile
    val press = actions.opening(alert)?.let { Modifier.press(shape, DeckTheme.colors.button, onClick = it) }
        ?: Modifier.background(DeckTheme.colors.button, shape)
    Row(press.fillMaxWidth().padding(start = 18.dp, top = 8.dp, end = 8.dp, bottom = 8.dp), spacedBy(Space.gap)) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp), spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), spacedBy(Space.gap), Alignment.CenterVertically) {
                Words(alert.title, Modifier.weight(1f), size = 20, bold = true, maxLines = 2)
                Words(whenText(alert.time), size = 16, color = DeckTheme.colors.muted, maxLines = 1)
            }
            Words(alert.text(actions), maxLines = 4)
            if (alert.actions.isNotEmpty() || alert.chat != null) {
                val side = if (actions.driver == DriverSide.LEFT) Alignment.Start else Alignment.End
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), spacedBy(Space.gap, side)) {
                    alert.chat?.let { chat ->
                        BigButton(stringResource(R.string.talk_reply), icon = DeckIcon.REPLY) { actions.showMessages(chat) }
                    }
                    alert.actions.take(2).forEach { action ->
                        BigButton(action.title, Modifier.weight(1f, fill = false)) { actions.alerts.press(alert, action) }
                    }
                }
            }
        }
        IconButton(
            DeckIcon.CLOSE, stringResource(R.string.alerts_dismiss, alert.title), Modifier.size(64.dp), fill = Color.Transparent,
        ) { actions.alerts.dismiss(setOf(alert.key)) }
    }
}
