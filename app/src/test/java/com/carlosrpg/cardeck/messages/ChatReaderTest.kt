package com.carlosrpg.cardeck.messages

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class ChatReaderTest {
    private val phrases = Phrases({ who, text -> "$who diz: $text" }, { who, group, text -> "$who, em $group, diz: $text" }, "um áudio")

    @Test
    fun `new is what came after the driver's own answer`() {
        val chat = chatOf("k", null, false, listOf(Line("Ana", "um", 1), Line(null, "dois", 2), Line("Ana", "três", 3)))!!
        assertThat(chat.name).isEqualTo("Ana")
        assertThat(chat.messages.map { it.unread }).containsExactly(false, false, true).inOrder()
        assertThat(chat.messages.map { it.mine }).containsExactly(false, true, false).inOrder()
    }

    @Test
    fun `without a line, or anybody's name, there is no conversation`() {
        assertThat(chatOf("k", "Ana", false, emptyList())).isNull()
        assertThat(chatOf("k", null, false, listOf(Line(null, "oi", 1)))).isNull()
        assertThat(chatOf("k", "Ana", false, listOf(Line("", "oi", 1)))!!.last.sender).isEqualTo("Ana")
    }

    @Test
    fun `aloud, each sender is named once and the group at first`() {
        val lines = listOf(Line("Ana", "um", 1), Line("Ana", "dois", 2), Line("Bruno", "", 3, voice = true))
        assertThat(chatOf("k", "Família", true, lines)!!.spoken(phrases)).isEqualTo("Ana, em Família, diz: um. dois. Bruno diz: um áudio")
        assertThat(chatOf("k", null, false, lines.take(1))!!.spoken(phrases)).isEqualTo("Ana diz: um")
    }

    @Test
    fun `with nothing new the last that somebody wrote is read`() {
        val chat = chatOf("k", null, false, listOf(Line("Ana", "um", 1), Line("Ana", "dois", 2), Line(null, "três", 3)))!!
        assertThat(chat.toRead().map { it.text }).containsExactly("dois")
    }

    @Test
    fun `only an error from before the sending says that it was not sent`() {
        assertThat(WhatsApp.delivery("""{"ok":true,"sent":true}""")).isEqualTo(Delivery.SENT)
        assertThat(WhatsApp.delivery("""{"ok":false,"error":"locked"}""")).isEqualTo(Delivery.NOT_SENT)
        assertThat(WhatsApp.delivery("""{"ok":false,"error":"no_answer"}""")).isEqualTo(Delivery.UNSURE)
        assertThat(WhatsApp.delivery("""{"ok":false,"error":"anything"}""")).isEqualTo(Delivery.UNSURE)
        assertThat(WhatsApp.delivery(null)).isEqualTo(Delivery.UNSURE)
        // Not let in: the notification's own button is tried.
        assertThat(WhatsApp.delivery("""{"ok":false,"error":"not_allowed"}""")).isNull()
    }

    @Test
    fun `the button of the notification sends only when nothing was asked of WhatsApp`() = runBlocking {
        val here = Address("c1", "a1")
        var pressed = 0
        suspend fun deliver(address: Address?, direct: Delivery?, works: Boolean = true) =
            deliver(address, { direct }) { pressed++; works }
        listOf(Delivery.SENT, Delivery.UNSURE, Delivery.NOT_SENT).forEach { assertThat(deliver(here, it)).isEqualTo(it) }
        assertThat(pressed).isEqualTo(0)
        assertThat(deliver(here, null)).isEqualTo(Delivery.SENT)
        assertThat(deliver(null, Delivery.UNSURE)).isEqualTo(Delivery.SENT)
        assertThat(pressed).isEqualTo(2)
        assertThat(deliver(null, null, works = false)).isEqualTo(Delivery.NOT_SENT)
    }

    @Test
    fun `WhatsApp is asked directly only when the account of the conversation is the only one open`() {
        fun status(vararg ids: String) = ids.joinToString(",", """{"ok":true,"accounts":[""", "]}") { """{"id":"$it","name":"x"}""" }
        assertThat(WhatsApp.isOnly("a1", status("a1"))).isTrue()
        assertThat(WhatsApp.isOnly("a1", status("a1", "a2"))).isFalse()
        assertThat(WhatsApp.isOnly("a1", status("a2"))).isFalse()
        assertThat(WhatsApp.isOnly("a1", status())).isFalse()
        assertThat(WhatsApp.isOnly("", status(""))).isFalse()
        listOf(null, "", """{"ok":false,"error":"not_allowed"}""").forEach { assertThat(WhatsApp.isOnly("a1", it)).isFalse() }
    }

    @Test
    fun `a conversation is known by the best name there is`() {
        assertThat(chatId("k", null, " ", "Ana")).isEqualTo(chatId("k", "Ana"))
        assertThat(chatId("k", "Ana")).isNotEqualTo(chatId("k", "Bruno"))
        assertThat(chatId("k", "Ana")).isNotEqualTo(chatId("j", "Ana"))
        assertThat(chatId("k", null)).isEqualTo(chatId("k"))
    }

    @Test
    fun `the driver is known by what identifies them, or else by name`() {
        val me = Who("Carla", null, null)
        assertThat(Who("Carla", null, null).isSame(me)).isTrue()
        assertThat(Who("Ana", null, null).isSame(me)).isFalse()
        assertThat(Who("Carla", "1", null).isSame(me)).isFalse()
        assertThat(Who("Eu", "1", null).isSame(Who("Carla", "1", null))).isTrue()
        assertThat(Who("Carla", null, "tel:1").isSame(Who("Carla", null, "tel:2"))).isFalse()
        assertThat(Who(null, null, null).isSame(Who(null, null, null))).isFalse()
        assertThat(me.isSame(null)).isFalse()
    }

    @Test
    fun `what an app writes is cut where it is read`() {
        val long = "x".repeat(300_000)
        val chat = chatOf("k", long, true, List(1_000) { Line(long, long, it.toLong()) })!!
        assertThat(chat.name).hasLength(LONG_NAME)
        assertThat(chat.messages).hasSize(MANY_LINES)
        assertThat(chat.last.time).isEqualTo(999)
        assertThat(chat.last.sender).hasLength(LONG_NAME)
        assertThat(chat.last.text).hasLength(LONG_TEXT)
    }
}
