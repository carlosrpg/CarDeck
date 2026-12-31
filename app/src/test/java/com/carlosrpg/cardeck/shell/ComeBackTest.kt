package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.window.AppWindow
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ComeBackTest {
    private val open = Past(open = true, front = true)
    private val minute = 60_000L

    @Test
    fun `it comes back where it was`() {
        assertThat(open.comeBack(minute)).isEqualTo(ComeBack.FRONT to open.copy(returns = listOf(minute)))
        assertThat(open.copy(front = false).comeBack(minute).first).isEqualTo(ComeBack.BEHIND)
    }

    @Test
    fun `not when the user had closed it`() {
        val closed = Past(front = true)
        assertThat(closed.comeBack(minute)).isEqualTo(ComeBack.NO to closed)
    }

    @Test
    fun `killed again and again, it waits for the user, also later`() {
        var past = open
        repeat(3) {
            val (what, next) = past.comeBack((it + 1) * minute)
            assertThat(what).isEqualTo(ComeBack.FRONT)
            past = next
        }
        val (what, after) = past.comeBack(4 * minute)
        assertThat(what).isEqualTo(ComeBack.NO)
        assertThat(after.comeBack(60 * minute).first).isEqualTo(ComeBack.NO)
        // Only the last ten minutes count.
        assertThat(past.comeBack(11 * minute)).isEqualTo(ComeBack.FRONT to past.copy(returns = listOf(2, 3, 11).map { it * minute }))
    }

    @Test
    fun `returns from before the car started again do not count`() {
        val old = open.copy(returns = listOf(900, 901, 902).map { it * minute })
        assertThat(old.comeBack(minute)).isEqualTo(ComeBack.FRONT to open.copy(returns = listOf(minute)))
    }

    @Test
    fun `it covers its own apps and the launcher, never what the user opened meanwhile`() {
        val usable = PxRect(0, 60, 1440, 1860)
        val whole = PxRect(0, 0, 1440, 1920)
        val card = AppWindow("map", PxRect(188, 916, 1418, 1449))
        fun may(vararg windows: AppWindow) = mayCover(windows.toList(), usable, "launcher")
        assertThat(may()).isTrue()
        assertThat(may(AppWindow("launcher", whole))).isTrue()
        assertThat(may(card, AppWindow("video", whole))).isTrue()
        assertThat(may(AppWindow("video", whole), card)).isFalse()
        assertThat(may(AppWindow("video", usable))).isFalse()
        assertThat(may(AppWindow(null, whole))).isNull()
        assertThat(mayCover(listOf(AppWindow("video", whole)), usable, home = null)).isFalse()
    }
}
