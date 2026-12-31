package com.carlosrpg.cardeck.messages

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [mine]: sent by the driver. [voice]: a voice message, which has no text. */
data class Message(
    val sender: String, val text: String, val time: Long, val mine: Boolean = false, val unread: Boolean = false,
    val voice: Boolean = false,
)

/** A conversation with a person or a [group]; [messages] oldest first, never empty. */
data class Chat(
    val id: String, val name: String, val messages: List<Message>, val group: Boolean = false, val picture: ImageBitmap? = null,
) {
    val last get() = messages.last()
    val unread get() = messages.count { it.unread }
}

/** Where an answer is. It is never sent without a tap on "send", also when its text was only picked. */
sealed interface Step {
    data object Listening : Step
    data class Draft(val text: String) : Step
    data class Sending(val text: String) : Step
    data object Sent : Step
    data class Failed(val text: String) : Step
}

data class Answer(val chat: String, val step: Step)

/** [ready] false: this version has no messages yet. [reading]: the conversation that is being read aloud. One [answer] at a time. */
data class MessagesState(
    val ready: Boolean = false, val chats: List<Chat> = emptyList(), val reading: String? = null, val answer: Answer? = null,
) {
    val unread get() = chats.sumOf { it.unread }

    /** Who wrote last first. */
    val newest by lazy { chats.sortedByDescending { it.last.time } }

    fun read(id: String) = change(id) { chat -> chat.copy(messages = chat.messages.map { it.copy(unread = false) }) }

    /** The answer has gone out: it is in the conversation, and what it answers was read. */
    fun sent(id: String, text: String, at: Long) =
        read(id).change(id) { it.copy(messages = it.messages + Message("", text, at, mine = true)) }

    private fun change(id: String, by: (Chat) -> Chat) = copy(chats = chats.map { if (it.id == id) by(it) else it })
}

/** The letters in place of a picture: of the first and the last name. Empty for a number. */
fun initials(name: String): String {
    val words = name.split(' ').filter { it.isNotEmpty() && Character.isLetter(it.codePointAt(0)) }
    return listOfNotNull(words.firstOrNull(), words.lastOrNull().takeIf { words.size > 1 })
        .joinToString("") { it.substring(0, it.offsetByCodePoints(0, 1)) }.uppercase()
}

/**
 * What the interface reads and asks of the conversations. **There is no real feed yet**: without one there is no conversation, so nothing
 * to ask of either. What answers here, after a moment, is the simulation of the emulator build and of the gallery.
 */
class Messages(private val scope: CoroutineScope, first: MessagesState = MessagesState(), private val dictated: String = "") {
    private val _state = MutableStateFlow(first)
    val state: StateFlow<MessagesState> = _state.asStateFlow()
    private var work: Job? = null

    private val isSending get() = _state.value.answer?.step is Step.Sending

    fun markRead(chat: String) = _state.update { it.read(chat) }

    /** Reads aloud what is new, or the last message; asked again it stops. */
    fun read(chat: String) {
        val on = _state.value.reading == chat
        quiet()
        if (on) return
        run {
            _state.update { it.copy(reading = chat) }
            delay(READING_MS)
            _state.update { it.read(chat).copy(reading = null) }
        }
    }

    fun dictate(chat: String) {
        if (isSending) return
        quiet()
        run {
            step(chat, Step.Listening)
            delay(LISTENING_MS)
            step(chat, Step.Draft(dictated))
        }
    }

    fun draft(chat: String, text: String) {
        if (isSending) return
        quiet()
        step(chat, Step.Draft(text))
    }

    /** What the draft says, or the answer that did not go out. */
    fun send(chat: String) {
        val text = when (val step = _state.value.answer?.takeIf { it.chat == chat }?.step) {
            is Step.Draft -> step.text
            is Step.Failed -> step.text
            else -> return
        }
        quiet()
        // Not [work]: nothing that is done meanwhile may stop an answer on its way.
        scope.launch {
            step(chat, Step.Sending(text))
            delay(SENDING_MS)
            _state.update { it.sent(chat, text, System.currentTimeMillis()) }
            step(chat, Step.Sent)
            delay(SENT_MS)
            // Another answer may have been started by now.
            _state.update { if (it.answer == Answer(chat, Step.Sent)) it.copy(answer = null) else it }
        }
    }

    /** Stops reading, listening and the answer, but not one that is on its way. */
    fun quiet() {
        work?.cancel()
        _state.update { it.copy(reading = null, answer = it.answer?.takeIf { answer -> answer.step is Step.Sending }) }
    }

    private fun step(chat: String, step: Step) = _state.update { it.copy(answer = Answer(chat, step)) }

    private fun run(block: suspend () -> Unit) {
        work?.cancel()
        work = scope.launch { block() }
    }

    private companion object {
        const val READING_MS = 5_000L
        const val LISTENING_MS = 2_500L
        const val SENDING_MS = 1_200L
        const val SENT_MS = 1_800L
    }
}
