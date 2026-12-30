package com.carlosrpg.cardeck.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class LayoutTest {
    @Test
    fun `every preset is valid in both orientations, for both driver sides`() {
        for (p in Preset.entries) for (grid in Grid.entries) for (side in DriverSide.entries) {
            val cards = DeckConfig(driverSide = side).cards(p.layout, grid)
            assertWithMessage("$p $grid $side").that(cards.isValid(grid)).isTrue()
        }
        assertThat(Preset.entries.map { it.id }).containsExactly("duo", "mini", "navegar", "coluna", "painel", "cinema").inOrder()
    }

    /** The cards of the prototype's LAYOUTS, read from its file, so that a typing mistake here cannot pass. */
    @Test
    fun `the presets are the prototype's`() {
        val source = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .map { it.resolve("design/project/Main.dc.html") }.first { it.exists() }.readText()
        val keys = mapOf(
            "nav" to AppCardId.NAV, "video" to AppCardId.VIDEO, "audio" to BuiltinCard.MEDIA, "energy" to BuiltinCard.AUTONOMY,
            "trip" to BuiltinCard.TRIPS, "apps" to BuiltinCard.FAVOURITES, "climate" to BuiltinCard.CLIMATE,
            "clock" to BuiltinCard.CLOCK, "assist" to BuiltinCard.ASSIST,
        )
        fun cards(text: String) = Regex("""(\w+): \[(\d+),(\d+),(\d+),(\d+)]""").findAll(text).associate { m ->
            val (col, row, cols, rows) = m.groupValues.drop(2).map(String::toInt)
            keys.getValue(m.groupValues[1]) to CellRect(col, row, cols, rows)
        }
        for (p in Preset.entries) {
            val line = Regex("""${p.id}: \{ name: '\w+', p: \{(.*?)}, l: \{(.*?)} }""").find(source)!!
            assertWithMessage("$p").that(p.layout.portrait).isEqualTo(cards(line.groupValues[1]))
            assertWithMessage("$p").that(p.layout.landscape).isEqualTo(cards(line.groupValues[2]))
        }
    }

    @Test
    fun `mirroring moves the controls to the right and undoes itself`() {
        val cards = Preset.COLUNA.layout.portrait
        val mirrored = cards.mirrored(Grid.PORTRAIT)
        assertThat(mirrored[BuiltinCard.MEDIA]).isEqualTo(CellRect(5, 1, 2, 3))
        assertThat(mirrored[AppCardId.NAV]).isEqualTo(CellRect(1, 1, 4, 12))
        assertThat(mirrored.mirrored(Grid.PORTRAIT)).isEqualTo(cards)
    }

    @Test
    fun `overlap, out of the grid, too small and empty are not valid`() {
        val nav = AppCardId.NAV
        val grid = Grid.PORTRAIT
        assertThat(mapOf<CardId, CellRect>(nav to CellRect(1, 1, 6, 6), BuiltinCard.CLOCK to CellRect(1, 7, 2, 3)).isValid(grid)).isTrue()
        assertThat(mapOf<CardId, CellRect>(nav to CellRect(1, 1, 6, 6), BuiltinCard.CLOCK to CellRect(1, 6, 2, 3)).isValid(grid)).isFalse()
        assertThat(mapOf<CardId, CellRect>(nav to CellRect(1, 8, 6, 6)).isValid(grid)).isFalse()
        assertThat(mapOf<CardId, CellRect>(nav to CellRect(1, 1, 2, 2)).isValid(grid)).isFalse()
        assertThat(emptyMap<CardId, CellRect>().isValid(grid)).isFalse()
    }

    @Test
    fun `every card fits its own sizes on an empty grid, and every pair can be arranged`() {
        val ids = BuiltinCard.entries + AppCardId("x")
        for (grid in Grid.entries) {
            for (id in ids) for (s in id.sizes(grid)) {
                val rect = CellRect(1, 1, s.cols, s.rows)
                assertWithMessage("$id $grid $s").that(rect.isInside(grid) && id.fits(rect, grid)).isTrue()
            }
            for (a in ids) for (b in ids) {
                val cards = mapOf(a to CellRect(0, 0, 0, 0), b to CellRect(0, 0, 0, 0)).arrangedOn(grid)
                assertWithMessage("$a $b $grid").that(cards.isValid(grid)).isTrue()
                assertThat(cards.keys).containsExactlyElementsIn(setOf(a, b))
            }
        }
    }

    @Test
    fun `every preset can be arranged in the other orientation without losing a card`() {
        for (p in Preset.entries) for (grid in Grid.entries) {
            val made = p.layout[grid].arrangedOn(grid.other)
            assertWithMessage("$p $grid").that(made.isValid(grid.other)).isTrue()
            assertThat(made.keys).isEqualTo(p.layout[grid].keys)
        }
    }

    @Test
    fun `an app card skips what is not installed`() {
        val card = AppCard("c1", "x", listOf("a", "b", "c"), chosen = "b")
        assertThat(card.appToShow { true }).isEqualTo("b")
        assertThat(card.appToShow { it != "b" }).isEqualTo("a")
        assertThat(card.copy(chosen = null).appToShow { it == "c" }).isEqualTo("c")
        assertThat(card.appToShow { false }).isNull()
    }
}
