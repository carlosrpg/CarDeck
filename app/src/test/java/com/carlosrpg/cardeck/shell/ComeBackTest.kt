package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.window.AppWindow
import com.carlosrpg.cardeck.window.HideReason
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
        fun may(vararg windows: AppWindow) = mayCover(windows.toList(), usable, "launcher", Past(), setOf("map"))
        assertThat(may()).isTrue()
        assertThat(may(AppWindow("launcher", whole))).isTrue()
        assertThat(may(card, AppWindow("video", whole))).isTrue()
        assertThat(may(AppWindow("video", whole), card)).isFalse()
        assertThat(may(AppWindow("video", usable))).isFalse()
        assertThat(may(AppWindow(null, whole))).isNull()
        assertThat(mayCover(listOf(AppWindow("video", whole)), usable, home = null, Past(), setOf("map"))).isFalse()
        val dialog = PxRect(300, 700, 1100, 1200)
        assertThat(may(AppWindow("video", dialog), AppWindow("video", whole))).isFalse()
        assertThat(may(AppWindow(null, dialog), AppWindow("video", whole))).isNull()
    }

    @Test
    fun `it covers every app that it had put there, of another layout or in the centre`() {
        val usable = PxRect(0, 60, 1440, 1860)
        val whole = PxRect(0, 0, 1440, 1920)
        val past = open.copy(apps = setOf("notes", "phone"), whole = setOf("phone")).comeBack(minute).second
        fun may(vararg windows: AppWindow) = mayCover(windows.toList(), usable, "launcher", past, setOf("map", "tube"))
        val card = AppWindow("tube", PxRect(188, 916, 1418, 1449))
        assertThat(may(card, AppWindow("map", PxRect(188, 108, 1418, 897)), AppWindow("launcher", whole))).isTrue()
        val centre = AppWindow("notes", PxRect(188, 108, 1418, 1587))
        assertThat(may(centre, AppWindow("launcher", whole))).isTrue()
        assertThat(may(centre, AppWindow("video", whole))).isTrue()
        assertThat(may(AppWindow("video", PxRect(300, 700, 1100, 1200)), centre)).isFalse()
        // One that cannot float was already over the whole screen, behind the deck. Any other the user has opened like that since.
        assertThat(may(AppWindow("phone", whole))).isTrue()
        assertThat(may(AppWindow("notes", whole))).isFalse()
        assertThat(may(AppWindow("map", whole))).isFalse()
    }

    @Test
    fun `it had the screen unless the user put an app there`() {
        val behind = open.copy(front = false)
        fun Past.at(reason: HideReason?, alone: Boolean = false, raising: Boolean = false) = seen(reason, alone, raising).front
        assertThat(behind.at(null)).isTrue()
        assertThat(open.at(HideReason.OTHER_APP)).isFalse()
        assertThat(open.at(HideReason.OTHER_APP, alone = true)).isTrue()
        assertThat(open.at(HideReason.REVERSE)).isTrue()
        assertThat(behind.at(HideReason.REVERSE)).isFalse()
        assertThat(open.at(HideReason.OTHER_APP, raising = true)).isTrue()
    }
}
