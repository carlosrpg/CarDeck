package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.random.Random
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

    /**
     * The windows for [cards] and the gaps, after making sure that they, the bars and the [apps] with their headers cover every pixel but
     * the eye once.
     */
    private fun check(frame: DeckFrame, apps: List<PxRect>, cards: Map<String, PxRect>, what: String): Tiles {
        val headers = apps.map(frame::header)
        // An app and its header are one place: they overlap each other, and nothing else.
        val places = apps.zip(headers) { app, header -> app.copy(top = minOf(app.top, header.top)) }
        val tiles = frame.centre.tiles(cards, apps + headers)
        val panes = listOf(frame.strip, frame.rail, frame.dock).filter { it.width > 0 } + tiles.areas.map { it.bounds } + tiles.gaps +
            frame.edges(apps + headers)
        val parts = places + panes
        parts.forEachIndexed { i, a ->
            assertWithMessage(what).that(frame.usable.holds(a, slack = 0)).isTrue()
            assertWithMessage("$what: $a over the eye").that(a.overlaps(frame.eye)).isFalse()
            parts.drop(i + 1).forEach { b -> assertWithMessage("$what: $a over $b").that(a.overlaps(b)).isFalse() }
        }
        assertWithMessage(what).that(area(frame.eye)).isEqualTo(1)
        // Inside, and nothing overlaps: so exactly the eye is open.
        assertWithMessage(what).that(parts.sumOf(::area)).isEqualTo(area(frame.usable) - 1)
        // Every card once, whole, at its own pixels.
        assertWithMessage(what).that(tiles.areas.flatMap { it.cards.toList() }).containsExactlyElementsIn(cards.toList())
        for (one in tiles.areas) for (card in one.cards.values) assertWithMessage(what).that(one.bounds.holds(card, slack = 0)).isTrue()
        return tiles
    }

    private fun DeckFrame.windows(tiles: Tiles, apps: List<PxRect>) =
        listOf(strip, rail, dock).count { it.width > 0 } + tiles.areas.size + tiles.gaps.size + edges(apps + apps.map(::header)).size +
            // The header and two corners.
            3 * apps.size

    private val both = listOf(true, false)

    /** Every screen, bars covered or not, side and rail. */
    private fun frames(caption: Int = 57) = screens.flatMap { screen ->
        bars.flatMap { b ->
            both.flatMap { cover ->
                DriverSide.entries.flatMap { side -> both.map { rail -> DeckFrame(screen, b, cover, side, rail, caption) to side } }
            }
        }
    }

    @Test
    fun `everything but the eye is covered once, for every preset, with and without app windows`() {
        for (caption in listOf(0, 57, 100)) for ((frame, side) in frames(caption)) for (preset in Preset.entries) {
            val what = "$preset ${frame.screen} ${frame.usable} $side rail=${frame.rail.width} caption=$caption"
            val cells = DeckConfig(driverSide = side).cards(preset.layout, frame.grid)
            val (apps, cards) = cells.entries.partition { it.key is AppCardId }
            check(frame, apps.map { frame.window(it.value) }, cards.associate { it.key.key to frame.cell(it.value) }, "$what apps")
            val alone = check(frame, emptyList(), cells.entries.associate { it.key.key to frame.cell(it.value) }, "$what no apps")
            assertWithMessage(what).that(alone).isEqualTo(Tiles(alone.areas.take(1), emptyList()))
        }
        for ((frame, _) in frames()) check(frame, listOf(frame.window(frame.grid.whole)), emptyMap(), "zoom")
    }

    @Test
    fun `and for random layouts`() {
        val random = Random(7)
        val frames = frames()
        repeat(2_000) { n ->
            val frame = frames[n % frames.size].first
            val cells = mutableListOf<CellRect>()
            repeat(random.nextInt(1, 40)) {
                val cols = random.nextInt(1, 7)
                val rows = random.nextInt(1, 7)
                val new = CellRect(random.nextInt(1, 13), random.nextInt(1, 13), cols, rows)
                if (new.isInside(frame.grid) && cells.none(new::overlaps)) cells += new
            }
            // An app needs the space for its header.
            val apps = cells.filter { it.rows > 1 }.take(random.nextInt(0, 4))
            val cards = (cells - apps.toSet()).withIndex().associate { (i, cell) -> "card $i" to frame.cell(cell) }
            check(frame, apps.map(frame::window), cards, "$n $apps $cells")
        }
    }

    @Test
    fun `few windows for each preset, as each new one costs time`() {
        fun counts(screen: PxRect) = Preset.entries.associate { preset ->
            val frame = DeckFrame(screen, bars[0], cover = true, DriverSide.LEFT, caption = 57)
            val (apps, cards) = DeckConfig().cards(preset.layout, frame.grid).entries.partition { it.key is AppCardId }
            val windows = apps.map { frame.window(it.value) }
            preset.name to frame.windows(check(frame, windows, cards.associate { it.key.key to frame.cell(it.value) }, "$preset"), windows)
        }
        assertThat(counts(screens[0]))
            .isEqualTo(mapOf("DUO" to 13, "MINI" to 13, "NAVEGAR" to 9, "COLUNA" to 9, "PAINEL" to 11, "CINEMA" to 9))
        assertThat(counts(screens[2]))
            .isEqualTo(mapOf("DUO" to 13, "MINI" to 13, "NAVEGAR" to 9, "COLUNA" to 9, "PAINEL" to 10, "CINEMA" to 10))
    }

    @Test
    fun `an app out of its cell gets its real hole, and a card that it lies over covers no more of it than itself`() {
        val frame = DeckFrame(screens[0], bars[0], cover = true, DriverSide.LEFT)
        check(frame, listOf(PxRect(400, 300, 1300, 900)), emptyMap(), "moved app")
        val card = frame.cell(CellRect(1, 1, 3, 4))
        val below = frame.cell(CellRect(1, 9, 6, 4))
        val app = PxRect(card.right - 50, card.top + 100, card.right + 500, card.bottom)
        val tiles = frame.centre.tiles(mapOf("card" to card, "below" to below), listOf(app))
        assertThat(tiles.areas.first { "card" in it.cards }.bounds).isEqualTo(card)
        val covered = tiles.areas.map { it.bounds } + tiles.gaps
        assertThat((covered - card).none(app::overlaps)).isTrue()
        // Together with the app, all of the centre.
        assertThat(frame.centre.without(covered + app)).isEmpty()
    }

    @Test
    fun `a header is shown again only when a newer window would hide it in its new place`() {
        val top = PxRect(0, 0, 100, 20)
        val foot = PxRect(0, 100, 100, 120)
        val areas = setOf("area 0", "area 1")
        fun order(newest: PxRect) = listOf("area 0" to PxRect(0, 200, 100, 300), "header" to top, "area 1" to newest)
        // The newer area is where the header was, and the header goes elsewhere.
        assertThat(hides(order(top), areas, mapOf("header" to foot))).isFalse()
        // The app has settled over a card of the newer area.
        assertThat(hides(order(foot), areas, mapOf("header" to foot))).isTrue()
        // The older one is below it anyway, and what is no area does not count.
        assertThat(hides(order(foot), setOf("area 0"), mapOf("header" to PxRect(0, 190, 100, 210)))).isFalse()
        assertThat(hides(order(foot), setOf("area 0"), mapOf("header" to foot))).isFalse()
    }

    @Test
    fun `what is kept under a page does not lie over a rail that is shown meanwhile`() {
        val wide = DeckFrame(screens[0], bars[0], cover = true, DriverSide.LEFT, showRail = false)
        val narrow = DeckFrame(screens[0], bars[0], cover = true, DriverSide.LEFT)
        val all = wide.centre.tiles(mapOf("card" to wide.cell(wide.grid.whole)), emptyList()).areas.single().bounds
        assertThat(all.overlaps(narrow.rail)).isTrue()
        assertThat(all.cut(narrow.centre)).isEqualTo(narrow.centre)
        assertThat(narrow.rail.cut(narrow.centre).width).isEqualTo(0)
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

    @Test
    fun `without a title bar no app has anything of ours over it, and the window starts where the header ends`() {
        for ((frame, _) in frames(caption = 0)) for (preset in Preset.entries) {
            for (cell in DeckConfig().cards(preset.layout, frame.grid).filterKeys { it is AppCardId }.values) {
                val window = frame.window(cell)
                assertThat(frame.header(window).bottom).isEqualTo(window.top)
                assertThat(frame.header(window).top).isEqualTo(frame.cell(cell).top)
            }
        }
    }

    @Test
    fun `the title bar is what was measured, unless the user says otherwise, and what Android does by itself until then`() {
        fun auto(measured: Int?, sdk: Int) = titleBarHeight(TitleBarChoice.AUTO, measured, sdk, usual = 56)
        assertThat(listOf(30, 33, 34, 35).map { auto(null, it) }).isEqualTo(listOf(56, 56, 0, 0))
        assertThat(auto(0, 30)).isEqualTo(0)
        assertThat(auto(57, 35)).isEqualTo(57)
        fun by(choice: TitleBarChoice, measured: Int?) = titleBarHeight(choice, measured, 30, usual = 56)
        assertThat(listOf(null, 0, 57).map { by(TitleBarChoice.WITH, it) }).isEqualTo(listOf(56, 56, 57))
        assertThat(listOf(null, 0, 57).map { by(TitleBarChoice.WITHOUT, it) }).isEqualTo(listOf(0, 0, 0))
    }
}
