package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class StraysTest {
    private val cell = PxRect(188, 89, 1418, 897)
    private val all = PxRect(0, 0, 1440, 1920)
    private val placed = mapOf("video" to cell, "map" to PxRect(188, 916, 1418, 1449))
    private val large = AppWindow("video", all)
    private val strays = Strays().apply { visible() }

    private fun Strays.visible(now: Long = 0) = toReturn(null, emptyList(), placed, now)
    private fun returns(now: Long, vararg windows: AppWindow, reason: HideReason = HideReason.OTHER_APP) =
        strays.toReturn(reason, windows.toList(), placed, now)

    @Test
    fun `an app of the deck that was enlarged or dragged is put back once`() {
        assertThat(returns(1_000, large)).isTrue()
        assertThat(strays.alone).isTrue()
        assertThat(returns(1_250, large)).isFalse()
        strays.visible(2_000)
        assertThat(returns(70_000, AppWindow("video", PxRect(400, 300, 1630, 1108)))).isTrue()
    }

    @Test
    fun `one that leaves again soon stays where it is, also later`() {
        returns(1_000, large)
        strays.visible(2_000)
        assertThat(returns(5_000, large)).isFalse()
        assertThat(returns(100_000, large)).isFalse()
    }

    @Test
    fun `never with another app in front, nor for an app of the deck that comes after it`() {
        assertThat(returns(1_000, AppWindow("launcher", all), large)).isFalse()
        assertThat(returns(1_250, large)).isFalse()
        assertThat(strays.alone).isFalse()
    }

    @Test
    fun `never over the camera or a projection, or after it`() {
        for (reason in HideReason.entries - HideReason.OTHER_APP - HideReason.SCREEN_UNKNOWN) {
            strays.visible()
            assertThat(returns(1_000, large, reason = reason)).isFalse()
            assertThat(returns(1_250, large)).isFalse()
        }
    }

    @Test
    fun `windows or an owner not known yet are waited for`() {
        assertThat(returns(750, reason = HideReason.SCREEN_UNKNOWN)).isFalse()
        assertThat(returns(1_000, AppWindow(null, all))).isFalse()
        assertThat(returns(1_250, large)).isTrue()
    }

    @Test
    fun `an app that the deck itself opened over the whole screen is left there`() {
        strays.forget()
        assertThat(returns(1_000, large)).isFalse()
    }
}
