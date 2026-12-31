package com.carlosrpg.cardeck.messages

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Test

class MessagesTest {
    private val state = MessagesState(
        ready = true,
        chats = listOf(
            Chat("a", "Ana Lima", listOf(Message("Ana Lima", "um", 1), Message("Ana Lima", "dois", 5, unread = true))),
            Chat("b", "Bruno", listOf(Message("Bruno", "oi", 9, unread = true))),
        ),
    )

    @Test
    fun `nothing stops an answer on its way`() {
        val sending = Answer("a", Step.Sending("oi"))
        val messages = Messages(CoroutineScope(Dispatchers.Unconfined), state.copy(answer = sending), "ditado")
        messages.dictate("b")
        messages.draft("b", "outro")
        assertThat(messages.state.value.answer).isEqualTo(sending)
        messages.read("b")
        assertThat(messages.state.value.answer).isEqualTo(sending)
        assertThat(messages.state.value.reading).isEqualTo("b")
        messages.quiet()
        assertThat(messages.state.value.answer).isEqualTo(sending)
        assertThat(messages.state.value.reading).isNull()
    }

    @Test
    fun `the conversations are ordered by their last message`() {
        assertThat(state.newest.map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(state.unread).isEqualTo(2)
    }

    @Test
    fun `initials are of the first and the last name, and a number has none`() {
        assertThat(initials("Ana Maria de Lima")).isEqualTo("AL")
        assertThat(initials("família")).isEqualTo("F")
        assertThat(initials("🚗 érica")).isEqualTo("É")
        assertThat(initials("+55 11 5555-0142")).isEmpty()
        assertThat(initials(" ")).isEmpty()
    }
}
