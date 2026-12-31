package com.carlosrpg.cardeck.messages

import androidx.compose.ui.graphics.ImageBitmap

/** [mine]: sent by the driver. [voice]: a voice message, which has no text. */
data class Message(
    val sender: String, val text: String, val time: Long, val mine: Boolean = false, val unread: Boolean = false,
    val voice: Boolean = false,
)

/** A conversation with a person or a [group], in the app called [app]; [messages] oldest first, never empty. */
data class Chat(
    val id: String, val name: String, val messages: List<Message>, val group: Boolean = false, val picture: ImageBitmap? = null,
    val app: String = "",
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

/**
 * [ready] false: Android's list of notifications has not come yet. [reading]: the conversation that is being read aloud. One [answer] at a
 * time. [unsure]: by conversation, the answer that may have gone out, until the driver closes it.
 */
data class MessagesState(
    val ready: Boolean = false, val chats: List<Chat> = emptyList(), val reading: String? = null, val answer: Answer? = null,
    val unsure: Map<String, String> = emptyMap(),
) {
    val unread get() = chats.sumOf { it.unread }

    /** Who wrote last first. */
    val newest by lazy { chats.sortedByDescending { it.last.time } }

    fun read(id: String) = change(id) { chat -> chat.copy(messages = chat.messages.map { it.copy(unread = false) }) }

    private fun change(id: String, by: (Chat) -> Chat) = copy(chats = chats.map { if (it.id == id) by(it) else it })
}

/** The letters in place of a picture: of the first and the last name. Empty for a number. */
fun initials(name: String): String {
    val words = name.split(' ').filter { it.isNotEmpty() && Character.isLetter(it.codePointAt(0)) }
    return listOfNotNull(words.firstOrNull(), words.lastOrNull().takeIf { words.size > 1 })
        .joinToString("") { it.substring(0, it.offsetByCodePoints(0, 1)) }.uppercase()
}
