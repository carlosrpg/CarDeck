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
        assertThat(cover(AppWindow("video", cell), AppWindow("map", below), now = 3_000)).isTrue()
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

    @Test
    fun `asked for once a second, and only a few times until the deck was visible or another cut`() {
        fun asks(from: Long) = (0 until 100).count { cover(AppWindow("video", all), now = from + it * 250L) }
        assertThat(cover(AppWindow("video", all), now = 1_000)).isTrue()
        assertThat(cover(AppWindow("video", all), now = 1_250)).isFalse()
        assertThat(asks(from = 2_000)).isEqualTo(4)
        cover(reason = null, now = 30_000)
        assertThat(asks(from = 31_000)).isEqualTo(5)
        left.cut(mapOf("map" to below), now = 60_000)
        assertThat(asks(from = 61_000)).isEqualTo(5)
    }

    @Test
    fun `its packages are those cut, until forgotten`() {
        assertThat(left.packages).containsExactly("video")
        cover(reason = null, now = 200_000)
        assertThat(left.packages).isEmpty()
    }
}
