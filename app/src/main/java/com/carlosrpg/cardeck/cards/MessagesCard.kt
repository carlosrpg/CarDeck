package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.messages.Chat
import com.carlosrpg.cardeck.messages.Message
import com.carlosrpg.cardeck.messages.MessagesState
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press

/** The conversations, as many as fit. A tap opens one, and the button on the driver's side reads it aloud. */
@Composable
internal fun MessagesCard(actions: CardActions) {
    val state by actions.messages.state.collectAsStateWithLifecycle()
    val new = if (state.unread > 0) pluralStringResource(R.plurals.new_count, state.unread, state.unread) else null
    DeckCard(Modifier.fillMaxSize(), BuiltinCard.MESSAGES, stringResource(R.string.card_messages), new) {
        if (state.chats.isEmpty()) return@DeckCard NoMessages(actions, state)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gap = 6.dp
            val count = ((maxHeight + gap) / (Space.touch + gap)).toInt().coerceAtLeast(1)
            // Fewer than fit share the height, up to a point.
            val row = ((maxHeight - gap * (count - 1)) / count).coerceIn(Space.touch, 72.dp)
            val wide = maxWidth
            Column(Modifier.fillMaxSize(), spacedBy(gap)) {
                state.newest.take(count).forEach { chat ->
                    Row(Modifier.fillMaxWidth().height(row), spacedBy(8.dp), Alignment.CenterVertically) {
                        val read = @Composable { ReadAloud(actions, state, chat) }
                        // The narrowest has room for the name only; its conversation has the button.
                        if (wide >= 300.dp && actions.driver == DriverSide.LEFT) read()
                        Row(
                            Modifier.weight(1f).fillMaxHeight()
                                .press(DeckTheme.style.tile, Color.Transparent) { actions.showMessages(chat.id) },
                            spacedBy(10.dp), Alignment.CenterVertically,
                        ) {
                            Avatar(chat, 44.dp)
                            Column(Modifier.weight(1f)) {
                                Words(chat.name, bold = true, maxLines = 1)
                                Words(chat.preview(actions), size = 16, color = DeckTheme.colors.muted, maxLines = 1)
                            }
                            if (wide >= 450.dp) {
                                Words(whenText(chat.last.time), size = TextSize.SMALL, color = DeckTheme.colors.muted, maxLines = 1)
                            }
                            Unread(chat.unread)
                        }
                        if (wide >= 300.dp && actions.driver == DriverSide.RIGHT) read()
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReadAloud(actions: CardActions, state: MessagesState, chat: Chat) {
    val reading = state.reading == chat.id
    IconButton(
        if (reading) DeckIcon.PAUSE else DeckIcon.VOLUME,
        stringResource(if (reading) R.string.message_stop else R.string.message_read_of, chat.name),
        Modifier.width(64.dp).fillMaxHeight(), main = reading || chat.unread > 0,
    ) { actions.messages.read(chat.id) }
}

/** The last message in one line; while its text is hidden, only that there is something new. */
@Composable
internal fun Chat.preview(actions: CardActions): String {
    if (!actions.showsMessages()) {
        return if (unread == 0) whenText(last.time) else pluralStringResource(R.plurals.message_count, unread, unread)
    }
    val from = if (last.mine) stringResource(R.string.message_you) else last.sender.takeIf { group }
    return listOfNotNull(from, last.words()).joinToString(": ")
}

@Composable
internal fun Message.words() = if (voice) stringResource(R.string.message_voice) else text

@Composable
internal fun NoMessages(actions: CardActions, state: MessagesState) {
    val access by actions.notificationAccess.collectAsStateWithLifecycle()
    val allow = Way(DeckIcon.SETTINGS, stringResource(R.string.how_to_allow), actions::showPermissions).takeIf { !access }
    val text = if (!access) R.string.talk_no_access else if (!state.ready) R.string.messages_not_ready else R.string.messages_none
    Notice(DeckIcon.MESSAGE, stringResource(text), actions, *listOfNotNull(allow).toTypedArray())
}
