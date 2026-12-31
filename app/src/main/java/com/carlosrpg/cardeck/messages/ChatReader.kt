package com.carlosrpg.cardeck.messages

import android.app.Notification
import android.app.Person
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap

/** One line of a conversation in a notification. [sender] null: the driver. */
internal data class Line(val sender: String?, val text: String, val time: Long, val voice: Boolean = false)

/** Android shortens what an app gives its notification, but not what an app puts there past it: nobody reads or hears more than this. */
internal const val LONG_NAME = 200
internal const val LONG_TEXT = 2_000
internal const val MANY_LINES = 25

/** Copies no more than it keeps. */
internal fun CharSequence.cut(to: Int) = subSequence(0, length.coerceAtMost(to)).toString()

/**
 * The conversation, not only the notification at [key]: some apps have one for all, and show another person in it. [who]: what tells them
 * apart, the best first.
 */
internal fun chatId(key: String, vararg who: String?) = "$key\n${who.firstOrNull { !it.isNullOrBlank() }.orEmpty().cut(LONG_NAME)}"

/** Somebody as a messaging app names them. */
internal data class Who(val name: String?, val key: String?, val uri: String?) {
    /** By what identifies them, or else by name. */
    fun isSame(other: Who?) = when {
        other == null -> false
        key != null || other.key != null -> key == other.key
        uri != null || other.uri != null -> uri == other.uri
        else -> !name.isNullOrBlank() && name == other.name
    }
}

/** Null without a line. What came after the driver's own last answer is new. */
internal fun chatOf(id: String, title: String?, group: Boolean, all: List<Line>, picture: ImageBitmap? = null): Chat? {
    val lines = all.takeLast(MANY_LINES).ifEmpty { return null }
    val answered = lines.indexOfLast { it.sender == null }
    val name = title?.ifBlank { null } ?: lines.lastOrNull { !it.sender.isNullOrBlank() }?.sender ?: return null
    return Chat(
        id, name.cut(LONG_NAME),
        lines.mapIndexed { i, it ->
            val mine = it.sender == null
            val sender = it.sender?.ifBlank { name }.orEmpty().cut(LONG_NAME)
            Message(sender, it.text.cut(LONG_TEXT), it.time, mine, unread = i > answered, voice = it.voice)
        },
        group, picture,
    )
}

/** The conversation that a notification of any messaging app tells of; null when it is none. */
@Suppress("DEPRECATION") // the typed calls are of Android 13
internal fun chatIn(sbn: StatusBarNotification, picture: ImageBitmap?): Chat? {
    val extras = sbn.notification.extras
    val group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
    val driver = extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)?.who()
    val written = Notification.MessagingStyle.Message.getMessagesFromBundleArray(extras.getParcelableArray(Notification.EXTRA_MESSAGES))
    val lines = written.takeLast(MANY_LINES).map {
        // An app may leave the driver out, or name them as it names the others.
        val sender = it.senderPerson?.who()?.takeIf { who -> !who.isSame(driver) }?.run { name.orEmpty() }
        val voice = it.extras.getString(WhatsApp.TYPE) in WhatsApp.VOICE
        Line(sender, it.text?.cut(LONG_TEXT).orEmpty(), it.timestamp, voice)
    }
    val title = (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
        ?: extras.getCharSequence(Notification.EXTRA_TITLE).takeIf { group })?.cut(LONG_NAME)
    val last = lines.lastOrNull { !it.sender.isNullOrBlank() }?.sender
    val id = chatId(sbn.key, extras.getString(WhatsApp.CHAT), sbn.notification.shortcutId, title, last)
    return chatOf(id, title, group, lines, picture)
}

private fun Person.who() = Who(name?.cut(LONG_NAME), key, uri)

/** What is read aloud: all that is new, or else the last that somebody wrote. */
internal fun Chat.toRead() = messages.filter { it.unread }.ifEmpty { listOf(messages.lastOrNull { !it.mine } ?: last) }

/** How the parts of a conversation are said, in the driver's language. */
internal class Phrases(
    val says: (who: String, text: String) -> String, val saysInGroup: (who: String, group: String, text: String) -> String,
    val voice: String,
)

/** Each sender once, then what they wrote; the group only at first. */
internal fun Chat.spoken(phrases: Phrases): String {
    val parts = mutableListOf<Pair<String, String>>()
    for (message in toRead()) {
        val text = if (message.voice) phrases.voice else message.text
        val last = parts.lastOrNull()
        if (last?.first == message.sender) parts[parts.lastIndex] = last.first to "${last.second}. $text"
        else parts += message.sender to text
    }
    return parts.mapIndexed { i, (who, text) ->
        when {
            who.isEmpty() -> text
            group && i == 0 -> phrases.saysInGroup(who, name, text)
            else -> phrases.says(who, text)
        }
    }.joinToString(". ")
}
