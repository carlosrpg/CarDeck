package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.notifications.Alert
import com.carlosrpg.cardeck.notifications.AlertsState
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press

/** The newest notifications, as many as fit. The whole card is one button, to their page. */
@Composable
internal fun AlertsCard(actions: CardActions) {
    val state by actions.alerts.state.collectAsStateWithLifecycle()
    val open = stringResource(R.string.alerts_open)
    val card = Modifier.fillMaxSize().then(
        if (state.all.isEmpty()) Modifier else {
            Modifier.semantics { onClick(open, null) }
                .press(DeckTheme.style.card, Color.Transparent, onClick = actions::showAlerts)
        },
    )
    val new = if (state.unread > 0) pluralStringResource(R.plurals.new_count, state.unread, state.unread) else null
    DeckCard(card, BuiltinCard.NOTIFICATIONS, stringResource(R.string.card_notifications), new) {
        if (state.all.isEmpty()) return@DeckCard NoAlerts(actions, state)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gap = 10.dp
            // Two lines of text only when that leaves none out.
            val roomy = (ROW + 20.dp + gap) * state.all.size - gap <= maxHeight
            val row = if (roomy) ROW + 20.dp else ROW
            val count = ((maxHeight + gap) / (row + gap)).toInt().coerceAtLeast(1)
            val time = maxWidth >= 300.dp
            Column(Modifier.fillMaxSize(), spacedBy(gap)) {
                state.newest.take(count).forEach { alert ->
                    Row(Modifier.fillMaxWidth().heightIn(max = row), spacedBy(gap), Alignment.CenterVertically) {
                        AppPicture(actions, alert.app, alert.appName, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Words(alert.title, bold = true, maxLines = 1)
                            Words(alert.text(actions), size = 16, color = DeckTheme.colors.muted, maxLines = if (roomy) 2 else 1)
                        }
                        if (time) Words(whenText(alert.time), size = TextSize.SMALL, color = DeckTheme.colors.muted, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A line of the title and one of the text. */
private val ROW = 44.dp

/** What somebody wrote is hidden as in the messages. */
@Composable
internal fun Alert.text(actions: CardActions) = if (message && !actions.showsMessages()) stringResource(R.string.message_new) else text

/** Why there is none, on the card and on the page. */
@Composable
internal fun NoAlerts(actions: CardActions, state: AlertsState) {
    val access by actions.notificationAccess.collectAsStateWithLifecycle()
    val allow = Way(DeckIcon.SETTINGS, stringResource(R.string.how_to_allow), actions::showPermissions).takeIf { state.ready && !access }
    val text = if (!state.ready) R.string.alerts_not_ready else if (!access) R.string.alerts_no_access else R.string.alerts_none
    Notice(DeckIcon.NOTIFICATIONS, stringResource(text), actions, *listOfNotNull(allow).toTypedArray())
}
