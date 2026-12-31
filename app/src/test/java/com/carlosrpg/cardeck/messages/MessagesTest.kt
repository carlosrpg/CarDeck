package com.carlosrpg.cardeck.messages

import com.google.common.truth.Truth.assertThat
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
    fun `the conversations are ordered by their last message`() {
        assertThat(state.newest.map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(state.unread).isEqualTo(2)
    }

    @Test
    fun `an answer is added to its own conversation, which was then read`() {
        val sent = state.sent("a", "já vou", 12)
        assertThat(sent.newest.first().last).isEqualTo(Message("", "já vou", 12, mine = true))
        assertThat(sent.unread).isEqualTo(1)
        assertThat(sent.chats[1]).isEqualTo(state.chats[1])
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
