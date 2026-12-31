package com.carlosrpg.cardeck.messages

import com.google.common.truth.Truth.assertThat
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Test

class LiveMessagesTest {
    private class Fake : Messenger {
        val sent = mutableListOf<String>()
        val marked = mutableListOf<String>()
        val lost = mutableListOf<Delivery>()
        var gone: Boolean? = null
        var delivery = CompletableDeferred<Delivery>()
        var heard = CompletableDeferred<String?>()
        var spoken = CompletableDeferred<Boolean>()

        override suspend fun read(chat: Chat) = spoken.await()
        override suspend fun dictate() = heard.await()
        override suspend fun send(chat: String, text: String): Delivery {
            sent += "$chat: $text"
            return delivery.await()
        }

        override fun lost(delivery: Delivery, gone: Boolean) {
            lost += delivery
            this.gone = gone
        }

        override fun markRead(chat: String) {
            marked += chat
        }
    }

    private val fake = Fake()
    private val messages = Messages(CoroutineScope(Dispatchers.Unconfined), messenger = fake)
    private val state get() = messages.state.value
    private fun chat(id: String, vararg times: Long) = chatOf(id, null, false, times.map { Line("Ana", "m$it", it) })!!

    init {
        messages.show(listOf(chat("a", 1, 2), chat("b", 3)))
    }

    @Test
    fun `an answer is sent once, and only by send`() {
        messages.draft("a", "já vou")
        assertThat(fake.sent).isEmpty()
        messages.send("b")
        assertThat(fake.sent).isEmpty()
        messages.send("a")
        messages.send("a")
        messages.draft("a", "outra")
        messages.dictate("a")
        messages.quiet()
        messages.send("a")
        assertThat(fake.sent).containsExactly("a: já vou")
        assertThat(state.answer).isEqualTo(Answer("a", Step.Sending("já vou")))
        fake.delivery.complete(Delivery.SENT)
        messages.send("a")
        assertThat(fake.sent).hasSize(1)
        assertThat(state.answer).isEqualTo(Answer("a", Step.Sent))
        assertThat(state.chats[0].last.mine).isTrue()
        assertThat(state.unread).isEqualTo(1)
    }

    @Test
    fun `one that did not go out waits for another tap`() {
        messages.draft("a", "já vou")
        messages.send("a")
        fake.delivery.complete(Delivery.NOT_SENT)
        assertThat(state.answer).isEqualTo(Answer("a", Step.Failed("já vou")))
        assertThat(fake.sent).hasSize(1)
        fake.delivery = CompletableDeferred()
        messages.send("a")
        assertThat(fake.sent).hasSize(2)
    }

    @Test
    fun `one that may have gone out is not offered again`() {
        messages.draft("a", "já vou")
        messages.send("a")
        fake.delivery.complete(Delivery.UNSURE)
        assertThat(state.answer).isNull()
        assertThat(state.chats[0].messages).hasSize(2)
        messages.send("a")
        assertThat(fake.sent).hasSize(1)
    }

    @Test
    fun `one that may have gone out stays on its page until it is closed`() {
        messages.opened("a")
        messages.draft("a", "já vou")
        messages.send("a")
        fake.delivery.complete(Delivery.UNSURE)
        messages.quiet()
        messages.draft("b", "ok")
        messages.show(listOf(chat("a", 1, 2, 5), chat("b", 3)))
        assertThat(state.unsure).containsExactly("a", "já vou")
        assertThat(fake.lost).isEmpty()
        messages.close("a")
        assertThat(state.unsure).isEmpty()
    }

    @Test
    fun `one that did not go out after its page was left is told once, and waits there for another tap`() {
        messages.opened("a")
        messages.draft("a", "já vou")
        messages.send("a")
        messages.left("a")
        messages.opened("b")
        fake.delivery.complete(Delivery.NOT_SENT)
        assertThat(fake.lost).containsExactly(Delivery.NOT_SENT)
        assertThat(fake.gone).isFalse()
        // The deck hides, or something else is read aloud.
        messages.left("b")
        messages.quiet()
        assertThat(state.answer).isEqualTo(Answer("a", Step.Failed("já vou")))
        messages.opened("a")
        messages.left("a")
        assertThat(state.answer).isNull()
        assertThat(fake.lost).hasSize(1)
    }

    /** The answer to "a" fails with its page open and the deck hidden. */
    private fun failUnseen(delivery: Delivery) {
        messages.opened("a")
        messages.draft("a", "já vou")
        messages.send("a")
        messages.look(false)
        messages.quiet()
        fake.delivery.complete(delivery)
        assertThat(fake.lost).isEmpty()
    }

    @Test
    fun `one that failed while the deck was hidden is told once when its page is left unseen, and stays there`() {
        failUnseen(Delivery.NOT_SENT)
        // The deck was back for too short a time to read it.
        messages.quiet()
        messages.left("a")
        assertThat(fake.lost).containsExactly(Delivery.NOT_SENT)
        assertThat(state.answer).isEqualTo(Answer("a", Step.Failed("já vou")))
        messages.look(true)
        messages.opened("a")
        messages.left("a")
        assertThat(fake.lost).hasSize(1)
        assertThat(state.answer).isNull()
    }

    @Test
    fun `one that may have gone out while the deck was hidden is told once when its page is left unseen`() {
        failUnseen(Delivery.UNSURE)
        messages.left("a")
        messages.left("a")
        assertThat(fake.lost).containsExactly(Delivery.UNSURE)
    }

    @Test
    fun `one that failed while the deck was hidden is not told when it was seen after that, or tried again`() {
        failUnseen(Delivery.NOT_SENT)
        messages.look(true)
        messages.left("a")
        assertThat(fake.lost).isEmpty()
        fake.delivery = CompletableDeferred()
        failUnseen(Delivery.NOT_SENT)
        fake.delivery = CompletableDeferred()
        messages.send("a")
        messages.left("a")
        assertThat(fake.lost).isEmpty()
    }

    @Test
    fun `one that failed unseen is told when its conversation goes`() {
        failUnseen(Delivery.NOT_SENT)
        messages.show(listOf(chat("b", 3)))
        messages.left("a")
        assertThat(fake.lost).containsExactly(Delivery.NOT_SENT)
        assertThat(fake.gone).isTrue()
    }

    @Test
    fun `one that may have gone out after its page was left is told once, and stays there`() {
        messages.opened("a")
        messages.draft("a", "já vou")
        messages.send("a")
        messages.left("a")
        fake.delivery.complete(Delivery.UNSURE)
        assertThat(fake.lost).containsExactly(Delivery.UNSURE)
        assertThat(state.unsure).containsExactly("a", "já vou")
    }

    @Test
    fun `with its page open one that did not go out is only shown there`() {
        messages.opened("a")
        messages.draft("a", "já vou")
        messages.send("a")
        fake.delivery.complete(Delivery.NOT_SENT)
        assertThat(state.answer).isEqualTo(Answer("a", Step.Failed("já vou")))
        assertThat(fake.lost).isEmpty()
    }

    @Test
    fun `one that failed goes with its conversation, also when nobody looked`() {
        messages.draft("a", "já vou")
        messages.send("a")
        fake.delivery.complete(Delivery.NOT_SENT)
        messages.show(listOf(chat("b", 3)))
        assertThat(state.answer).isNull()
    }

    @Test
    fun `one that may have gone out is told when its page goes`() {
        messages.opened("a")
        messages.draft("a", "já vou")
        messages.send("a")
        fake.delivery.complete(Delivery.UNSURE)
        messages.show(listOf(chat("b", 3)))
        assertThat(state.unsure).isEmpty()
        assertThat(fake.lost).containsExactly(Delivery.UNSURE)
    }

    @Test
    fun `what was dictated is a draft, and nothing when none was heard`() {
        messages.dictate("a")
        assertThat(state.answer).isEqualTo(Answer("a", Step.Listening))
        fake.heard.complete("oi")
        assertThat(state.answer).isEqualTo(Answer("a", Step.Draft("oi")))
        fake.heard = CompletableDeferred(null as String?)
        messages.dictate("a")
        assertThat(state.answer).isNull()
        assertThat(fake.sent).isEmpty()
    }

    @Test
    fun `stopped, what is heard later is dropped`() {
        messages.dictate("a")
        messages.quiet()
        fake.heard.complete("oi")
        assertThat(state.answer).isNull()
    }

    @Test
    fun `read to the end it is no longer new, but what came meanwhile is, and the app is not told`() {
        messages.read("a")
        assertThat(state.reading).isEqualTo("a")
        messages.show(listOf(chat("a", 1, 2, 5), chat("b", 3)))
        fake.spoken.complete(true)
        assertThat(state.reading).isNull()
        assertThat(state.chats[0].messages.map { it.unread }).containsExactly(false, false, true).inOrder()
        assertThat(fake.marked).isEmpty()
    }

    @Test
    fun `not read to the end it stays new`() {
        messages.read("a")
        messages.read("a")
        assertThat(state.reading).isNull()
        assertThat(state.unread).isEqualTo(3)
    }

    @Test
    fun `one that its app takes back is not read on`() {
        messages.read("a")
        messages.show(listOf(chat("b", 3)))
        assertThat(state.reading).isNull()
        assertThat(state.chats.map { it.id }).containsExactly("b")
    }

    @Test
    fun `marked as read it stays so when the same notification comes again`() {
        messages.markRead("a")
        messages.show(listOf(chat("a", 1, 2), chat("b", 3)))
        assertThat(fake.marked).containsExactly("a")
        assertThat(state.unread).isEqualTo(1)
    }

    @Test
    fun `a conversation goes with its notification, unless an answer is on its way`() {
        messages.draft("a", "já vou")
        messages.show(listOf(chat("b", 3)))
        assertThat(state.chats.map { it.id }).containsExactly("b")
        assertThat(state.answer).isNull()

        messages.draft("b", "ok")
        messages.send("b")
        messages.show(emptyList())
        assertThat(state.chats.map { it.id }).containsExactly("b")
        fake.delivery.complete(Delivery.UNSURE)
        assertThat(state.chats).isEmpty()
        assertThat(state.unsure).isEmpty()
        assertThat(fake.lost).containsExactly(Delivery.UNSURE)
    }

    @Test
    fun `one that did not go out to a conversation that is gone leaves nothing of it`() {
        messages.draft("a", "já vou")
        messages.send("a")
        messages.show(emptyList())
        fake.delivery.complete(Delivery.NOT_SENT)
        assertThat(state.chats).isEmpty()
        assertThat(state.answer).isNull()
        assertThat(fake.lost).containsExactly(Delivery.NOT_SENT)
    }

    @Test
    fun `an answer to Ana is dropped when her notification goes over to Bruno`() {
        val ana = chatOf(chatId("k", null, "Ana"), null, false, listOf(Line("Ana", "oi", 1)))!!
        val bruno = chatOf(chatId("k", null, "Bruno"), null, false, listOf(Line("Bruno", "olá", 2)))!!
        messages.show(listOf(ana))
        messages.draft(ana.id, "já vou")
        messages.show(listOf(bruno))
        assertThat(state.answer).isNull()
        messages.send(ana.id)
        messages.send(bruno.id)
        assertThat(fake.sent).isEmpty()
    }

    @Test
    fun `silence waits until the voice has stopped`() = runBlocking {
        var silent = false
        val slow = object : Messenger by fake {
            override suspend fun read(chat: Chat) = try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { delay(50) }
                silent = true
            }
        }
        val messages = Messages(this, messenger = slow)
        messages.show(listOf(chat("a", 1)))
        messages.read("a")
        delay(10)
        messages.silence()
        assertThat(silent).isTrue()
    }

    @Test
    fun `what arrives while an answer is on its way is still new`() {
        messages.draft("a", "já vou")
        messages.send("a")
        messages.show(listOf(chat("a", 1, 2, 5), chat("b", 3)))
        fake.delivery.complete(Delivery.SENT)
        assertThat(state.chats[0].messages.map { it.unread }).containsExactly(false, false, true, false).inOrder()
        assertThat(state.chats[0].last.text).isEqualTo("já vou")
    }

    @Test
    fun `two taps before anything has run send once`() {
        val queue = ArrayDeque<Runnable>()
        val later = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = queue.addLast(block)
        }
        val messages = Messages(CoroutineScope(later), messenger = fake)
        messages.show(listOf(chat("a", 1)))
        messages.draft("a", "já vou")
        messages.send("a")
        messages.send("a")
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertThat(fake.sent).containsExactly("a: já vou")
    }
}
