package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class GeometryTest {
    private val screens = listOf(PxRect(0, 0, 1440, 1920), PxRect(0, 0, 1080, 1920), PxRect(0, 0, 1920, 1080))
    private val bars = listOf(Bars(top = 57, bottom = 42), Bars(top = 150, bottom = 300), Bars(left = 133, top = 57), Bars())

    private fun frames() = screens.flatMap { s ->
        bars.flatMap { b -> listOf(true, false).flatMap { c -> DriverSide.entries.map { DeckFrame(s, b, c, it) } } }
    }

    private fun area(r: PxRect) = r.width.toLong() * r.height

    @Test
    fun `apps, panes and gaps cover every pixel once, for every preset`() {
        for (frame in frames()) for (preset in Preset.entries) {
            val (apps, cards) = preset.layout[frame.grid].entries.partition { it.key is AppCardId }.let { (a, c) ->
                a.map { frame.cell(it.value) } to c.map { frame.cell(it.value) }
            }
            val panes = cards + listOf(frame.strip, frame.rail, frame.dock)
            val parts = apps + panes + frame.fillers(apps, panes)
            val what = "$preset ${frame.screen} ${frame.usable}"
            parts.forEachIndexed { i, a ->
                assertWithMessage(what).that(frame.usable.holds(a, slack = 0)).isTrue()
                parts.drop(i + 1).forEach { b -> assertWithMessage("$what: $a over $b").that(a.overlaps(b)).isFalse() }
            }
            assertWithMessage(what).that(parts.sumOf(::area)).isEqualTo(area(frame.usable) - if (apps.isEmpty()) 1 else 0)
        }
    }

    @Test
    fun `an app out of its cell gets its real hole, and nothing else opens`() {
        val frame = DeckFrame(screens[0], bars[0], cover = true, DriverSide.LEFT)
        val app = PxRect(400, 300, 1300, 900)
        val panes = listOf(frame.strip, frame.rail, frame.dock)
        assertThat(frame.fillers(listOf(app), panes).sumOf(::area)).isEqualTo(area(frame.usable) - area(app) - panes.sumOf(::area))
    }

    @Test
    fun `cover lies over the bars at least as tall as they are, fit stays between them`() {
        val tall = Bars(top = 150, bottom = 300)
        val cover = DeckFrame(screens[0], tall, cover = true, DriverSide.LEFT)
        assertThat(cover.strip).isEqualTo(PxRect(0, 0, 1440, 150))
        assertThat(cover.dock).isEqualTo(PxRect(0, 1620, 1440, 1920))
        val fit = DeckFrame(screens[0], tall, cover = false, DriverSide.LEFT)
        assertThat(fit.strip.top).isEqualTo(150)
        assertThat(fit.dock.bottom).isEqualTo(1620)
    }

    @Test
    fun `the rail is on the driver's side`() {
        assertThat(DeckFrame(screens[0], Bars(), true, DriverSide.LEFT).rail.left).isEqualTo(0)
        assertThat(DeckFrame(screens[0], Bars(), true, DriverSide.RIGHT).rail.right).isEqualTo(1440)
    }

    @Test
    fun `near forgives rounding only`() {
        val r = PxRect(100, 100, 500, 500)
        assertThat(r.near(PxRect(102, 97, 503, 500))).isTrue()
        assertThat(r.near(PxRect(100, 100, 500, 510))).isFalse()
        assertThat(r.near(PxRect(110, 110, 490, 490))).isFalse()
    }
}
