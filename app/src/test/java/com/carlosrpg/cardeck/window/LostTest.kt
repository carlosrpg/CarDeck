package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class LostTest {
    private val top = PxRect(188, 89, 1418, 897)
    private val below = PxRect(188, 916, 1418, 1449)
    private val centre = PxRect(188, 89, 1418, 1725)
    private val layout = mapOf("map" to top, "video" to below)
    private val map = AppWindow("map", top)
    private val video = AppWindow("video", below)
    private val lost = Lost()

    private fun look(now: Long, vararg windows: AppWindow) = lost.look(layout, windows.toList(), emptySet(), now)

    @Test
    fun `an app away for less than a second is not lost`() {
        assertThat(look(0, map)).isFalse()
        assertThat(lost.isMissing("video")).isTrue()
        assertThat(look(900, map)).isFalse()
        assertThat(look(950, map, video)).isFalse()
        // The time starts again.
        assertThat(look(1_100, map)).isFalse()
        assertThat(look(2_000, map)).isFalse()
        assertThat(lost.apps).isEmpty()
    }

    @Test
    fun `checked four times a second it is reported once, after a second`() {
        val reports = (0L..3_000L step 250).filter { look(it, map) }
        assertThat(reports).containsExactly(1_000L)
        assertThat(lost.apps).containsExactly("video")
    }

    @Test
    fun `it is reported although it passes the second between two checks`() {
        assertThat(listOf(0L, 900, 1_150, 1_400).filter { look(it, map) }).containsExactly(1_150L)
    }

    @Test
    fun `after Back it is gone at the second look, but not at the first`() {
        fun look(now: Long, vararg windows: AppWindow) = lost.look(layout, windows.toList(), emptySet(), now, asked = true)
        look(0, map, video)
        assertThat(look(250, map)).isFalse()
        assertThat(look(500, map)).isTrue()
        assertThat(lost.apps).containsExactly("video")
    }

    @Test
    fun `an app that is seen again is reported too, once`() {
        look(0, map)
        look(1_000, map)
        assertThat(look(1_250, map, video)).isTrue()
        assertThat(lost.apps).isEmpty()
        assertThat(look(1_500, map, video)).isFalse()
    }

    @Test
    fun `clear forgets, and the time starts again`() {
        look(0, map)
        look(1_000, map)
        lost.clear()
        assertThat(lost.apps).isEmpty()
        assertThat(lost.isMissing("video")).isFalse()
        assertThat(look(1_250, map)).isFalse()
        assertThat(look(2_250, map)).isTrue()
    }

    @Test
    fun `under an app in the centre the layout's windows are not its screens`() {
        fun look(now: Long, vararg windows: AppWindow) = lost.look(mapOf("calendar" to centre), windows.toList(), layout.keys, now)
        assertThat(look(0, AppWindow("calendar", centre))).isFalse()
        assertThat(look(500, map, video)).isFalse()
        assertThat(look(1_500, map, video)).isTrue()
        assertThat(lost.apps).containsExactly("calendar")
    }

    @Test
    fun `nor under an enlarged card, whose neighbour is still there`() {
        fun look(now: Long, vararg windows: AppWindow) = lost.look(mapOf("video" to centre), windows.toList(), setOf("map"), now)
        look(0, map)
        assertThat(look(1_000, map)).isTrue()
        assertThat(lost.apps).containsExactly("video")
    }

    @Test
    fun `a sign-in in its place is the app's own screen, and so is a window whose owner is not known yet`() {
        for (owner in listOf("com.google.android.gms", null)) {
            look(0, map, AppWindow(owner, below))
            assertThat(look(5_000, map, AppWindow(owner, below))).isFalse()
        }
    }
}
