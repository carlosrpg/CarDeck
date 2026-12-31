package com.carlosrpg.cardeck.window

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class FocusTest {
    @Test
    fun `a Back waits while a sheet has the focus and for the rest of a moment after it has gone`() {
        assertThat(focusReturnsIn(held = true, lost = 0, now = 10_000)).isEqualTo(150)
        assertThat(focusReturnsIn(held = false, lost = 10_000, now = 10_000)).isEqualTo(150)
        assertThat(focusReturnsIn(held = false, lost = 10_000, now = 10_100)).isEqualTo(50)
        assertThat(focusReturnsIn(held = false, lost = 10_000, now = 10_150)).isEqualTo(0)
        assertThat(focusReturnsIn(held = false, lost = 10_000, now = 99_000)).isEqualTo(0)
    }
}
