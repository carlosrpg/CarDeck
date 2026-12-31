package com.carlosrpg.cardeck.messages

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What reads, listens and sends. It tells the driver itself why something did not work. */
interface Messenger {
    /** Returns when it was read to the end; false: it was not. Cancelled, it is silent. */
    suspend fun read(chat: Chat): Boolean

    /** One sentence of the driver's; null when none was heard. Cancelled, it no longer listens. */
    suspend fun dictate(): String?

    /** Called once for each tap on "send". */
    suspend fun send(chat: String, text: String): Delivery

    /** An answer did not go out, or may have, and its conversation is [gone] or not on the screen: the driver would not see it there. */
    fun lost(delivery: Delivery, gone: Boolean)
    fun markRead(chat: String)
}

/** The simulation of the emulator build and of the gallery. */
class Rehearsal(private val dictated: String) : Messenger {
    override suspend fun read(chat: Chat): Boolean {
        delay(5_000)
        return true
    }

    override suspend fun dictate(): String {
        delay(2_500)
        return dictated
    }

    override suspend fun send(chat: String, text: String): Delivery {
        delay(1_200)
        return Delivery.SENT
    }

    override fun lost(delivery: Delivery, gone: Boolean) = Unit
    override fun markRead(chat: String) = Unit
}

/**
 * What the interface reads and asks of the conversations. Main thread only. The conversations are those with a notification: when that
 * goes (read on the phone, or the phone has left the car), so do they.
 */
class Messages(
    private val scope: CoroutineScope, first: MessagesState = MessagesState(), dictated: String = "",
    private val messenger: Messenger = Rehearsal(dictated),
) {
    private val _state = MutableStateFlow(first)
    val state: StateFlow<MessagesState> = _state.asStateFlow()
    private var work: Job? = null

    /** The ids that [show] had last; null: nobody shows any, they are the first ones. */
    private var known: Set<String>? = null

    /** By conversation, the time of the last message that was read or answered here: its notification may stay as it is. */
    private val readUntil = HashMap<String, Long>()

    /** The conversation whose page is open. */
    private var open: String? = null

    /** The deck can be seen. */
    private var seen = true

    /** What became of an answer on the page that is [open], while nobody could see it. */
    private var untold: Delivery? = null

    private val isSending get() = _state.value.answer?.step is Step.Sending

    /** All the conversations there are now. */
    fun show(chats: List<Chat>) {
        known = chats.mapTo(HashSet()) { it.id }
        readUntil.keys.retainAll(known!!)
        // What its app took back is not read on: its owner may have left the car.
        val at = _state.value.run { reading ?: answer?.takeIf { !it.isGoing(it.chat) }?.chat }
        if (at != null && at !in known!!) quiet()
        if (_state.value.unsure.keys.any { it !in known!! }) messenger.lost(Delivery.UNSURE, gone = true)
        if (open !in known!!) {
            if (untold == Delivery.NOT_SENT) messenger.lost(Delivery.NOT_SENT, gone = true)
            untold = null
        }
        _state.update {
            val now = chats.map { chat -> chat.read(readUntil[chat.id] ?: Long.MIN_VALUE) }
            // An app takes the notification back when it is answered: the driver still has to see that the answer went out.
            val answered = it.chats.filter { chat -> chat.id !in known!! && it.answer?.isGoing(chat.id) == true }
            val answer = it.answer?.takeIf { answer -> answer.isGoing(answer.chat) || answer.chat in known!! }
            it.copy(ready = true, chats = now + answered, answer = answer, unsure = it.unsure.filterKeys { id -> id in known!! })
        }
    }

    fun markRead(chat: String) {
        messenger.markRead(chat)
        find(chat)?.let { read(chat, it.last.time) }
    }

    /** Reads aloud what is new, or the last message; asked again it stops. */
    fun read(chat: String) {
        val on = _state.value.reading == chat
        quiet()
        val wanted = find(chat)
        if (on || wanted == null) return
        run {
            _state.update { it.copy(reading = chat) }
            // Only here: the app is told only by a tap on "mark as read".
            if (messenger.read(wanted)) read(chat, wanted.last.time)
            _state.update { it.copy(reading = null) }
        }
    }

    fun dictate(chat: String) {
        if (isSending) return
        untold = null
        quiet()
        run {
            step(chat, Step.Listening)
            val text = messenger.dictate()
            if (text.isNullOrBlank()) _state.update { it.copy(answer = null) } else step(chat, Step.Draft(text))
        }
    }

    fun draft(chat: String, text: String) {
        if (isSending) return
        untold = null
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
        untold = null
        quiet()
        // What comes after this moment has not been answered.
        val until = find(chat)?.last?.time
        // Before anything else can run: a second tap finds nothing to send.
        step(chat, Step.Sending(text))
        // Not [work]: nothing that is done meanwhile may stop an answer on its way.
        scope.launch {
            val delivery = messenger.send(chat, text)
            val isHere = known?.contains(chat) != false
            if (delivery != Delivery.SENT) {
                if (!isHere || chat != open) messenger.lost(delivery, gone = !isHere) else if (!seen) untold = delivery
            }
            when (delivery) {
                Delivery.NOT_SENT -> {
                    if (isHere) return@launch step(chat, Step.Failed(text))
                    _state.update { it.copy(answer = null) }
                }
                Delivery.UNSURE ->
                    _state.update { it.copy(answer = null, unsure = if (isHere) it.unsure + (chat to text) else it.unsure) }
                Delivery.SENT -> {
                    if (until != null) read(chat, until)
                    val sent = Message("", text, System.currentTimeMillis(), mine = true)
                    change(chat) { it.copy(messages = it.messages + sent) }
                    step(chat, Step.Sent)
                    delay(SENT_MS)
                    // Another answer may have been started by now.
                    _state.update { if (it.answer == Answer(chat, Step.Sent)) it.copy(answer = null) else it }
                }
            }
            known?.let { ids -> _state.update { it.copy(chats = it.chats.filter { chat -> chat.id in ids }) } }
        }
    }

    /** The driver has seen that the answer to [chat] may have gone out. */
    fun close(chat: String) = _state.update { it.copy(unsure = it.unsure - chat) }

    /** [quiet], and waits until nothing can be heard any more. */
    suspend fun silence() {
        quiet()
        work?.join()
    }

    fun opened(chat: String) {
        open = chat
    }

    fun left(chat: String) {
        val missed = untold.takeIf { open == chat }
        if (missed != null) {
            // No longer the open page: a failed answer stays there, as one that failed after the page was left.
            open = null
            untold = null
            messenger.lost(missed, gone = false)
        }
        // Else it was seen there.
        if (_state.value.answer?.chat == chat) quiet()
        if (open == chat) open = null
    }

    /** Whether the deck can be seen, and long enough to read what is on its page. */
    fun look(can: Boolean) {
        seen = can
        if (can) untold = null
    }

    /** Stops reading, listening and the answer, but not one that is on its way, nor one that failed and was not seen on its page. */
    fun quiet() {
        work?.cancel()
        _state.update {
            val stays = it.answer?.run { step is Step.Sending || step is Step.Failed && (chat != open || untold != null) } == true
            it.copy(reading = null, answer = it.answer.takeIf { stays })
        }
    }

    private fun find(chat: String) = _state.value.chats.find { it.id == chat }

    private fun read(chat: String, until: Long) {
        readUntil[chat] = until
        change(chat) { it.read(until) }
    }

    private fun change(chat: String, by: (Chat) -> Chat) =
        _state.update { it.copy(chats = it.chats.map { c -> if (c.id == chat) by(c) else c }) }

    /** What came after [until] is still new. */
    private fun Chat.read(until: Long) = copy(messages = messages.map { if (it.time <= until) it.copy(unread = false) else it })

    private fun Answer.isGoing(id: String) = chat == id && (step is Step.Sending || step == Step.Sent)

    private fun step(chat: String, step: Step) = _state.update { it.copy(answer = Answer(chat, step)) }

    private fun run(block: suspend () -> Unit) {
        val before = work
        before?.cancel()
        work = scope.launch {
            // It first has to fall silent, or let go of the microphone.
            before?.join()
            block()
        }
    }

    private companion object {
        const val SENT_MS = 1_800L
    }
}
