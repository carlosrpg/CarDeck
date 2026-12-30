package com.carlosrpg.cardeck.shell.lab

import com.carlosrpg.cardeck.window.HideReason
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class UnlessHiddenTest {
    private val never = flow<Int> { awaitCancellation() }

    @Test
    fun `a deck that stays hidden ends the wait`() = runBlocking {
        assertThat(unlessHidden(never, flowOf(HideReason.CAMERA), patience = 20)).isNull()
    }

    @Test
    fun `hidden for a moment does not`() = runBlocking {
        val hidden = flow {
            emit(HideReason.CAMERA)
            delay(20)
            emit(null)
        }
        val late = flow {
            delay(600)
            emit(7)
        }
        assertThat(unlessHidden(late, hidden, patience = 300)).isEqualTo(7)
    }
}
