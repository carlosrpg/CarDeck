package com.carlosrpg.cardeck.window

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class AttemptsTest {
    private var kept = 0

    private fun start() = Attempts(kept) { kept = it }

    @Test
    fun `cut short it is asked again at once, but not for ever, and the next start asks too`() {
        val attempts = start()
        assertThat(List(5) { attempts.may() }).containsExactly(true, true, true, false, false).inOrder()
        assertThat(start().may()).isTrue()
    }

    @Test
    fun `after a failure five starts go by without it`() {
        val refused = start()
        assertThat(refused.may()).isTrue()
        refused.failed()
        assertThat(refused.may()).isFalse()
        val later = List(6) { start().let { a -> listOf(a.may(), a.may()) } }
        assertThat(later.take(5).flatten()).doesNotContain(true)
        assertThat(later[5]).containsExactly(true, true)
    }
}
