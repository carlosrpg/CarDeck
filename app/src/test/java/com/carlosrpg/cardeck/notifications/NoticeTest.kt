package com.carlosrpg.cardeck.notifications

import android.app.Notification
import com.carlosrpg.cardeck.messages.Address
import com.carlosrpg.cardeck.messages.Line
import com.carlosrpg.cardeck.messages.chatId
import com.carlosrpg.cardeck.messages.chatOf
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class NoticeTest {
    private fun notice(key: String, group: String? = null, summary: Boolean = false) =
        Notice(Alert(key, "com.example.chat", "Conversas", "t", "x", 1), group, summary)

    @Test
    fun `a notification that only says that something runs is no news`() {
        assertThat(Traits().isNews).isTrue()
        assertThat(Traits(Notification.CATEGORY_MESSAGE).isNews).isTrue()
        listOf(
            Traits(clearable = false), Traits(own = true), Traits(minimal = true), Traits(player = true), Traits(underWay = true),
            Traits(Notification.CATEGORY_NAVIGATION), Traits(Notification.CATEGORY_SERVICE), Traits(Notification.CATEGORY_TRANSPORT),
        ).forEach { assertThat(it.isNews).isFalse() }
    }

    @Test
    fun `the summary of a group shows only without its members`() {
        val all = listOf(notice("sum", "g", true), notice("a", "g"), notice("lone", "h", true), notice("b"))
        assertThat(listed(all).map { it.key }).containsExactly("a", "lone", "b").inOrder()
        assertThat(listed(all.take(1)).map { it.key }).containsExactly("sum")
    }

    @Test
    fun `what somebody wrote is known without the word of its app`() {
        fun written(
            category: String? = null, chat: Boolean = false, messages: Boolean = false, lines: Boolean = false, takesText: Boolean = false,
        ) = isWritten(category, chat, messages, lines, takesText)
        assertThat(written()).isFalse()
        assertThat(written(Notification.CATEGORY_REMINDER)).isFalse()
        listOf(
            written(Notification.CATEGORY_MESSAGE), written(Notification.CATEGORY_EMAIL), written(Notification.CATEGORY_SOCIAL),
            written(chat = true), written(messages = true), written(lines = true), written(takesText = true),
        ).forEach { assertThat(it).isTrue() }
    }

    private fun talk(key: String, who: String, address: Address? = null) =
        key to Entry(notice(key), chatOf(chatId(key, who), null, false, listOf(Line(who, "oi", 1))), address)

    @Test
    fun `a conversation is not found once its notification has gone over to another`() {
        val ana = chatId("k", "Ana")
        assertThat(mapOf(talk("k", "Ana")).of(ana)).isNotNull()
        assertThat(mapOf(talk("k", "Bruno")).of(ana)).isNull()
    }

    @Test
    fun `an answer goes directly only when one account has the conversation`() {
        val first = talk("k", "c1", Address("c1", "a1"))
        val other = talk("j", "c2", Address("c2", "a2"))
        val same = talk("m", "c1", Address("c1", "a2"))
        val id = chatId("k", "c1")
        assertThat(mapOf(first, other).address(id)).isEqualTo(Address("c1", "a1"))
        assertThat(mapOf(first, other, same).address(id)).isNull()
        assertThat(mapOf(talk("k", "c1", Address("c1", ""))).address(id)).isNull()
        assertThat(mapOf(talk("k", "c1")).address(id)).isNull()
        assertThat(mapOf(other).address(id)).isNull()
    }

    @Test
    fun `dismissed goes what was seen, and a summary with the last of its group`() {
        fun entries(vararg all: Notice) = all.associate { it.alert.key to Entry(it) }
        val sum = notice("sum", "g", true)
        val a = notice("a", "g")
        val b = notice("b", "g")
        val both = mapOf("a" to "g", "b" to "g")
        assertThat(entries(sum, a, b).dismissed(listOf(a.alert, b.alert), both)).containsExactly("a", "b", "sum")
        assertThat(entries(sum, a, b).dismissed(listOf(a.alert), both)).containsExactly("a")
        // One that the deck does not list, or has not read yet: Android would take it too.
        assertThat(entries(sum, a, b).dismissed(listOf(a.alert, b.alert), both + ("download" to "g"))).containsExactly("a", "b")
        assertThat(entries(sum, a, notice("lone", "h", true)).dismissed(listOf(a.alert.copy(time = 0)), both)).isEmpty()
        assertThat(entries(notice("c")).dismissed(listOf(notice("c").alert), emptyMap())).containsExactly("c")
    }
}
