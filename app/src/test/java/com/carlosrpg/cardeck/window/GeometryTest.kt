package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class GeometryTest {
    private val screens = listOf(PxRect(0, 0, 1440, 1920), PxRect(0, 0, 1080, 1920), PxRect(0, 0, 1920, 1080))
    private val bars = listOf(Bars(top = 57, bottom = 42), Bars(top = 150, bottom = 300), Bars(left = 133, top = 57), Bars())

    private fun area(r: PxRect) = r.width.toLong() * r.height

    private fun checkTiles(frame: DeckFrame, apps: List<PxRect>, cards: List<PxRect>, what: String) {
        val panes = cards + listOf(frame.strip, frame.rail, frame.dock)
        val parts = apps + panes + frame.fillers(apps, panes)
        parts.forEachIndexed { i, a ->
            assertWithMessage(what).that(frame.usable.holds(a, slack = 0)).isTrue()
            assertWithMessage("$what: $a over the eye").that(a.overlaps(frame.eye)).isFalse()
            parts.drop(i + 1).forEach { b -> assertWithMessage("$what: $a over $b").that(a.overlaps(b)).isFalse() }
        }
        assertWithMessage(what).that(area(frame.eye)).isEqualTo(1)
        // Inside, and nothing overlaps: so exactly the eye is open.
        assertWithMessage(what).that(parts.sumOf(::area)).isEqualTo(area(frame.usable) - 1)
    }

    @Test
    fun `everything but the eye is covered once, for every preset, with and without app windows`() {
        for (screen in screens) for (b in bars) for (cover in listOf(true, false)) for (side in DriverSide.entries) {
            val frame = DeckFrame(screen, b, cover, side)
            for (preset in Preset.entries) {
                val what = "$preset ${frame.screen} ${frame.usable} $side"
                val (apps, cards) = DeckConfig(driverSide = side).cards(preset.layout, frame.grid).entries.partition { it.key is AppCardId }
                val holes = apps.map { frame.cell(it.value) }
                val others = cards.map { frame.cell(it.value) }
                checkTiles(frame, holes, others, "$what apps")
                checkTiles(frame, emptyList(), holes + others, "$what no apps")
            }
            checkTiles(frame, emptyList(), listOf(frame.centre), "sheet ${frame.usable} $side")
            checkTiles(frame, listOf(frame.cell(frame.grid.whole)), emptyList(), "zoom ${frame.usable} $side")
        }
    }

    @Test
    fun `an app out of its cell gets its real hole, and nothing else opens`() {
        val frame = DeckFrame(screens[0], bars[0], cover = true, DriverSide.LEFT)
        checkTiles(frame, listOf(PxRect(400, 300, 1300, 900)), emptyList(), "moved app")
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
