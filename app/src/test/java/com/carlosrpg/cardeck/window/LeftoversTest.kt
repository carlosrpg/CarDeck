package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class LeftoversTest {
    private val cell = PxRect(188, 89, 1418, 897)
    private val below = PxRect(188, 916, 1418, 1449)
    private val all = PxRect(0, 0, 1440, 1920)
    private val left = Leftovers().apply { cut(mapOf("video" to cell), now = 0) }

    private fun cover(vararg apps: AppWindow, now: Long = 1_000, reason: HideReason? = HideReason.OTHER_APP) =
        left.toCover(reason, apps.toList(), mapOf("map" to below), now)

    @Test
    fun `an app of the layout before that comes up late is covered, full screen or in its old cell`() {
        assertThat(cover(AppWindow("video", all))).isTrue()
        assertThat(cover(AppWindow("video", cell), AppWindow("map", below))).isTrue()
    }

    @Test
    fun `an owner not known yet is waited for`() {
        assertThat(cover(AppWindow(null, all))).isFalse()
        assertThat(cover(AppWindow("video", all))).isTrue()
    }

    @Test
    fun `an app that is not ours is left alone, and what comes after it full screen too`() {
        assertThat(cover(AppWindow("settings", all))).isFalse()
        assertThat(cover(AppWindow("video", all))).isFalse()
    }

    @Test
    fun `after a full-screen sign-in closes, the app in its cell is covered and the deck returns`() {
        assertThat(cover(AppWindow("login", all))).isFalse()
        assertThat(cover(AppWindow("video", cell))).isTrue()
    }

    @Test
    fun `the camera, a projection and our own page stay in front`() {
        for (reason in HideReason.entries - HideReason.OTHER_APP) assertThat(cover(AppWindow("video", all), reason = reason)).isFalse()
        assertThat(cover(AppWindow("video", all))).isTrue()
    }

    @Test
    fun `forgotten only after the deck was visible for a while`() {
        assertThat(cover(reason = HideReason.CAMERA, now = 100_000)).isFalse()
        assertThat(cover(reason = null, now = 101_000)).isFalse()
        assertThat(cover(AppWindow("video", all), now = 102_000)).isTrue()
        assertThat(cover(reason = null, now = 200_000)).isFalse()
        assertThat(cover(AppWindow("video", all), now = 201_000)).isFalse()
    }

    @Test
    fun `nothing was cut, nothing is covered`() {
        left.clear()
        assertThat(cover(AppWindow("video", all))).isFalse()
    }
}
