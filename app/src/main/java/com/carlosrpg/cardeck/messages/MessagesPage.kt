package com.carlosrpg.cardeck.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.isMoving
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.Avatar
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.NoMessages
import com.carlosrpg.cardeck.cards.ReadAloud
import com.carlosrpg.cardeck.cards.Unread
import com.carlosrpg.cardeck.cards.preview
import com.carlosrpg.cardeck.cards.showsMessages
import com.carlosrpg.cardeck.cards.toDriver
import com.carlosrpg.cardeck.cards.whenText
import com.carlosrpg.cardeck.cards.words
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.notifications.opening
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press

/** The conversations, or the one whose id is [open]. */
@Composable
internal fun MessagesPage(actions: CardActions, open: String?) {
    val state by actions.messages.state.collectAsStateWithLifecycle()
    val chat = state.chats.find { it.id == open }
    if (chat != null) return Conversation(actions, state, chat)
    // It is gone: or the first Back would do nothing that can be seen.
    if (open != null) LaunchedEffect(open) { actions.showMessages() }
    SheetFrame(stringResource(R.string.card_messages), Modifier.fillMaxSize(), actions::goBack) {
        if (state.chats.isEmpty()) Box(Modifier.weight(1f)) { NoMessages(actions, state) }
        else LazyColumn(Modifier.weight(1f), verticalArrangement = spacedBy(Space.gap)) {
            items(state.newest, { it.id }) { Line(actions, state, it) }
        }
        MessagesInMotion(actions.car, actions.messagesInMotion, actions::allowMessagesInMotion)
    }
}

/** Also in the settings. Only to show more takes a stop, and one that is proven. */
@Composable
internal fun MessagesInMotion(car: CarRepository, on: Boolean, onChange: (Boolean) -> Unit) = ToggleRow(
    stringResource(R.string.messages_in_motion), on, filled = true,
    enabled = on || !isMoving(car.shown(CarGroup.DRIVE)), onChange = onChange,
)

@Composable
private fun Line(actions: CardActions, state: MessagesState, chat: Chat) = Row(
    Modifier.fillMaxWidth().height(84.dp), spacedBy(Space.gap), Alignment.CenterVertically,
) {
    val left = actions.driver == DriverSide.LEFT
    if (left) ReadAloud(actions, state, chat)
    Row(
        Modifier.weight(1f).fillMaxHeight().press(DeckTheme.style.tile, DeckTheme.colors.button) { actions.showMessages(chat.id) }
            .padding(horizontal = 16.dp),
        spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Avatar(chat, 56.dp)
        Column(Modifier.weight(1f), spacedBy(2.dp)) {
            Words(chat.name, size = 21, bold = true, maxLines = 1)
            Words(chat.preview(actions), color = DeckTheme.colors.muted, maxLines = 1)
        }
        Column(verticalArrangement = spacedBy(4.dp), horizontalAlignment = Alignment.End) {
            Words(
                listOf(chat.app, whenText(chat.last.time)).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.widthIn(max = 260.dp),
                size = 16, color = DeckTheme.colors.muted, maxLines = 1,
            )
            Unread(chat.unread)
        }
    }
    if (!left) ReadAloud(actions, state, chat)
}

@Composable
private fun Conversation(actions: CardActions, state: MessagesState, chat: Chat) {
    // What was being answered here is not what is answered in the next one.
    DisposableEffect(chat.id) {
        actions.messages.opened(chat.id)
        onDispose { actions.messages.left(chat.id) }
    }
    val alerts by actions.alerts.state.collectAsStateWithLifecycle()
    val open = alerts.all.find { it.chat == chat.id }?.let { actions.opening(it) }
    val title = listOf(chat.name, chat.app).filter { it.isNotEmpty() }.joinToString(" · ")
    SheetFrame(title, Modifier.fillMaxSize(), { actions.showMessages() }, stringResource(R.string.messages_back), {
        open?.let { BigButton(stringResource(R.string.talk_open_app), onClick = it) }
    }) {
        if (actions.showsMessages()) Bubbles(chat) else Hidden(chat)
        Answering(actions, state, chat)
    }
}

/** The newest at the foot, as in every messenger. */
@Composable
private fun ColumnScope.Bubbles(chat: Chat) = LazyColumn(
    Modifier.weight(1f).fillMaxWidth(), reverseLayout = true, verticalArrangement = spacedBy(8.dp, Alignment.Bottom),
) {
    items(chat.messages.asReversed()) { message ->
        val colors = DeckTheme.colors
        val ink = if (message.mine) colors.onAccent else colors.text
        Box(Modifier.fillMaxWidth(), if (message.mine) Alignment.CenterEnd else Alignment.CenterStart) {
            CompositionLocalProvider(LocalContentColor provides ink) {
                Column(
                    Modifier.widthIn(max = 560.dp)
                        .background(if (message.mine) colors.accent else colors.button, DeckTheme.style.tile)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    spacedBy(2.dp),
                ) {
                    if (chat.group && !message.mine) {
                        Words(message.sender, size = TextSize.SMALL, bold = true, color = colors.accentText, maxLines = 1)
                    }
                    Words(message.words(), size = 20)
                    Words(
                        whenText(message.time), Modifier.align(Alignment.End), TextSize.SMALL,
                        color = if (message.mine) ink else colors.muted, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** While the car moves: who it is and how many are new, in letters that a glance reads. */
@Composable
private fun ColumnScope.Hidden(chat: Chat) = Column(
    Modifier.weight(1f).fillMaxWidth(), spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    Avatar(chat, 104.dp)
    val text = if (chat.unread > 0) pluralStringResource(R.plurals.message_count, chat.unread, chat.unread) else {
        stringResource(R.string.message_none_new)
    }
    Words(text, size = TextSize.TITLE, bold = true, align = TextAlign.Center)
    Words(stringResource(R.string.message_hidden), color = DeckTheme.colors.muted, align = TextAlign.Center)
}

/** What can be done with the conversation, and in its place the answer while there is one. As high in every state. */
@Composable
private fun Answering(actions: CardActions, state: MessagesState, chat: Chat) = Column(
    Modifier.fillMaxWidth().heightIn(min = 168.dp), spacedBy(Space.gap, Alignment.Bottom),
) {
    val messages = actions.messages
    val high = Modifier.weight(1f).height(84.dp)
    val send = @Composable { modifier: Modifier, text: Int ->
        BigButton(stringResource(text), modifier, main = true, size = 21, icon = DeckIcon.SEND) { messages.send(chat.id) }
    }
    val cancel = @Composable { modifier: Modifier ->
        BigButton(stringResource(R.string.cancel), modifier, size = 21, onClick = messages::quiet)
    }
    val step = state.answer?.takeIf { it.chat == chat.id }?.step
    val unsure = state.unsure[chat.id]
    // Until it is closed: it must not be sent again without a look, and nothing else is offered meanwhile.
    if (step == null && unsure != null) {
        Status(DeckIcon.WARNING, stringResource(R.string.talk_unsure), DeckTheme.colors.warning)
        Status(null, unsure)
        BigButton(stringResource(R.string.close), Modifier.fillMaxWidth().height(84.dp), size = 21) { messages.close(chat.id) }
        return@Column
    }
    when (step) {
        null -> {
            QuickReplies { messages.draft(chat.id, it) }
            val reading = state.reading == chat.id
            val read = stringResource(if (reading) R.string.message_stop else R.string.message_read)
            val reply = stringResource(R.string.message_reply)
            val seen = stringResource(R.string.message_mark)
            val alike = listOf(read, reply, seen)
            Row(horizontalArrangement = spacedBy(Space.gap)) {
                // The most used nearest to the driver.
                listOf<@Composable () -> Unit>(
                    {
                        RailButton(
                            if (reading) DeckIcon.PAUSE else DeckIcon.VOLUME, read, high, on = reading || chat.unread > 0, onCard = true,
                            alike = alike, size = TextSize.LABEL,
                        ) { messages.read(chat.id) }
                    },
                    {
                        RailButton(DeckIcon.VOICE, reply, high, onCard = true, alike = alike, size = TextSize.LABEL) {
                            messages.dictate(chat.id)
                        }
                    },
                    {
                        RailButton(
                            DeckIcon.CHECK, seen, high, enabled = chat.unread > 0, onCard = true, alike = alike, size = TextSize.LABEL,
                        ) { messages.markRead(chat.id) }
                    },
                ).toDriver(actions).forEach { it() }
            }
        }
        Step.Listening -> {
            Status(DeckIcon.VOICE, stringResource(R.string.voice_listening), DeckTheme.colors.accentText)
            Row { cancel(high) }
        }
        is Step.Draft -> {
            Status(null, step.text)
            Row(horizontalArrangement = spacedBy(Space.gap)) {
                listOf<@Composable () -> Unit>(
                    { send(high, R.string.message_send) },
                    {
                        BigButton(stringResource(R.string.message_again), high, size = 21, icon = DeckIcon.VOICE) {
                            messages.dictate(chat.id)
                        }
                    },
                    { cancel(high) },
                ).toDriver(actions).forEach { it() }
            }
        }
        is Step.Sending -> Status(DeckIcon.SEND, stringResource(R.string.message_sending))
        Step.Sent -> Status(DeckIcon.CHECK, stringResource(R.string.message_sent), DeckTheme.colors.accentText)
        is Step.Failed -> {
            Status(DeckIcon.WARNING, stringResource(R.string.message_failed), DeckTheme.colors.warning)
            Row(horizontalArrangement = spacedBy(Space.gap)) {
                listOf<@Composable () -> Unit>({ send(high, R.string.try_again) }, { cancel(high) }).toDriver(actions).forEach { it() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickReplies(onPick: (String) -> Unit) = FlowRow(
    horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp),
) {
    listOf(R.string.reply_driving, R.string.reply_soon, R.string.reply_later, R.string.reply_ok).map { stringResource(it) }
        .forEach { text -> BigButton(text) { onPick(text) } }
}

@Composable
private fun Status(icon: DeckIcon?, text: String, color: Color = LocalContentColor.current) = Row(
    Modifier.fillMaxWidth().heightIn(min = 72.dp).background(DeckTheme.colors.button, DeckTheme.style.tile)
        .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 18.dp, vertical = 10.dp),
    spacedBy(Space.gap), Alignment.CenterVertically,
) {
    icon?.let { Glyph(it, size = 34, color = color) }
    Words(text, size = 22, bold = true, color = color, maxLines = 4)
}
