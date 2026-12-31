package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class GeometryTest {
    @Test
    fun `under a sheet only what is still in the centre stays over an app`() {
        val screen = PxRect(0, 0, 1440, 1920)
        fun frame(side: DriverSide, rail: Boolean = true, cover: Boolean = true) =
            DeckFrame(screen, Bars(top = 80, bottom = 140), cover, side, rail)
        val left = frame(DriverSide.LEFT)
        val header = left.header(left.window(CellRect(1, 1, 6, 6)))
        assertThat(left.staysUnderSheet(header)).isTrue()
        assertThat(frame(DriverSide.RIGHT).staysUnderSheet(header)).isFalse()
        val wide = frame(DriverSide.LEFT, rail = false)
        assertThat(left.staysUnderSheet(wide.header(wide.window(CellRect(1, 1, 6, 6))))).isFalse()
        assertThat(frame(DriverSide.LEFT, cover = false).staysUnderSheet(header)).isFalse()
    }

    private val screens = listOf(PxRect(0, 0, 1440, 1920), PxRect(0, 0, 1080, 1920), PxRect(0, 0, 1920, 1080))
    private val bars = listOf(Bars(top = 57, bottom = 42), Bars(top = 150, bottom = 300), Bars(left = 133, top = 57), Bars())

    private fun area(r: PxRect) = r.width.toLong() * r.height

    /** [headed]: the apps have a header, which may be partly above the window. */
    private fun checkTiles(frame: DeckFrame, apps: List<PxRect>, cards: List<PxRect>, what: String, headed: Boolean = false) {
        val panes = cards + listOf(frame.strip, frame.rail, frame.dock).filter { it.width > 0 }
        val headers = if (headed) apps.map(frame::header) else emptyList()
        // An app and its header are one place: they overlap each other, and nothing else.
        val places = apps.mapIndexed { i, app -> headers.getOrNull(i)?.let { app.copy(top = minOf(app.top, it.top)) } ?: app }
        val parts = places + panes + frame.fillers(apps, panes + headers)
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
    fun `no gap lies over a header, whatever the height of Android's title bar`() {
        for (screen in screens) for (caption in listOf(0, 57, 100)) for (preset in Preset.entries) {
            val frame = DeckFrame(screen, bars[0], cover = true, DriverSide.LEFT, caption = caption)
            val (apps, cards) = DeckConfig().cards(preset.layout, frame.grid).entries.partition { it.key is AppCardId }
            checkTiles(frame, apps.map { frame.window(it.value) }, cards.map { frame.cell(it.value) }, "$preset $caption", headed = true)
        }
    }

    @Test
    fun `everything but the eye is covered once, for every preset, with and without app windows`() {
        val both = listOf(true, false)
        for (screen in screens) for (b in bars) for (cover in both) for (side in DriverSide.entries) for (rail in both) {
            val frame = DeckFrame(screen, b, cover, side, rail)
            for (preset in Preset.entries) {
                val what = "$preset ${frame.screen} ${frame.usable} $side rail=$rail"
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
    fun `without the rail the cards take its width, and nothing else changes`() {
        for (screen in screens) for (side in DriverSide.entries) {
            val with = DeckFrame(screen, bars[0], true, side)
            val without = DeckFrame(screen, bars[0], true, side, showRail = false)
            assertThat(without.rail.width).isEqualTo(0)
            assertThat(without.centre.width - with.centre.width).isEqualTo(with.rail.width - with.gapBeside(side))
            assertThat(without.centre.copy(left = 0, right = 0)).isEqualTo(with.centre.copy(left = 0, right = 0))
            assertThat(listOf(without.strip, without.dock, without.eye)).isEqualTo(listOf(with.strip, with.dock, with.eye))
        }
    }

    /** The margin on the other side of the centre, which the rail's side gets too when it is hidden. */
    private fun DeckFrame.gapBeside(side: DriverSide) =
        if (side == DriverSide.LEFT) usable.right - centre.right else centre.left - usable.left

    @Test
    fun `near forgives rounding only`() {
        val r = PxRect(100, 100, 500, 500)
        assertThat(r.near(PxRect(102, 97, 503, 500))).isTrue()
        assertThat(r.near(PxRect(100, 100, 500, 510))).isFalse()
        assertThat(r.near(PxRect(110, 110, 490, 490))).isFalse()
    }

    @Test
    fun `an app's header fills the top of its cell and ends where Android's title bar ends, so it hides nothing of the app`() {
        for (caption in listOf(57, 100, 0)) {
            val frame = DeckFrame(screens[0], bars[0], cover = true, DriverSide.LEFT, caption = caption)
            val whole = frame.grid.whole
            val window = frame.window(whole)
            val header = frame.header(window)
            assertThat(header.height).isAtLeast(76)
            assertThat(header).isEqualTo(frame.cell(whole).copy(bottom = window.top + caption))
            assertThat(window.bottom).isEqualTo(frame.cell(whole).bottom)
        }
    }
}
