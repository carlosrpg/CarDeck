package com.carlosrpg.cardeck.notifications

import android.app.Notification
import com.carlosrpg.cardeck.messages.Address
import com.carlosrpg.cardeck.messages.Chat

/** What tells news from noise. [own]: of the deck itself. [minimal]: its app asked for no attention at all. */
internal data class Traits(
    val category: String? = null, val clearable: Boolean = true, val own: Boolean = false, val minimal: Boolean = false,
    val player: Boolean = false, val underWay: Boolean = false,
) {
    /** Not a running service, the route, the player or a download under way: its end is the news. */
    val isNews get() = clearable && !own && !minimal && !player && !underWay && category !in NOT_NEWS
}

private val NOT_NEWS = setOf(Notification.CATEGORY_SERVICE, Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_NAVIGATION)

/** An [alert] with its place in the [group] of its app. [summary]: it only stands for the others of the group. */
internal data class Notice(val alert: Alert, val group: String? = null, val summary: Boolean = false)

/** A summary says nothing that the members of its group do not, so it shows only without them. */
internal fun listed(all: Collection<Notice>): List<Alert> {
    val withMembers = all.filter { !it.summary }.mapNotNull { it.group }.toSet()
    return all.filter { !it.summary || it.group !in withMembers }.map { it.alert }
}

/**
 * Whether somebody wrote it, so that its text is hidden in motion. The [category] is the word of its app, and many give none: a [chat],
 * raw [messages], the [lines] of an inbox or a button that [takesText] say it too.
 */
internal fun isWritten(category: String?, chat: Boolean, messages: Boolean, lines: Boolean, takesText: Boolean) =
    chat || messages || lines || takesText || category in WRITTEN

private val WRITTEN = setOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_EMAIL, Notification.CATEGORY_SOCIAL)

/** A notification as it was read. [address]: where WhatsApp Automotive has its conversation. */
internal class Entry(val notice: Notice, val chat: Chat? = null, val address: Address? = null, val notification: Notification? = null)

/** The one that has the conversation [chat] now: its notification may have gone over to another. */
internal fun Map<String, Entry>.of(chat: String) = values.find { it.chat?.id == chat }

/** Where to send an answer to [chat] directly. Null when it is not known for sure which account that would be. */
internal fun Map<String, Entry>.address(chat: String): Address? =
    of(chat)?.address?.takeIf { a -> a.account.isNotEmpty() && values.count { it.address?.chat == a.chat } == 1 }

/**
 * What goes when the driver dismisses [alerts]: not one that has changed since they saw it, that is news. With the last of a group goes
 * its summary, which was not on the list and would come up in its place. Android takes all the others of the group with a summary, so
 * [members], the group of each one that it has now by key and without the summaries, may not hold one that the driver has not seen.
 */
internal fun Map<String, Entry>.dismissed(alerts: List<Alert>, members: Map<String, String?>): Set<String> {
    val gone = alerts.filter { this[it.key]?.notice?.alert?.time == it.time }.map { it.key }.toSet()
    val groups = gone.mapNotNull { this[it]?.notice?.group } - (members - gone).values.toSet()
    return gone + filterValues { it.notice.summary && it.notice.group in groups }.keys
}
