package com.carlosrpg.cardeck.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class GridTest {
    private val areas = listOf(
        PxRect(0, 0, 1440, 1920), PxRect(0, 0, 1080, 1920), PxRect(0, 0, 1920, 1080), PxRect(133, 57, 1427, 1741),
    )

    /** Inside the area, not over each other, and as many pixels as the area: then there is no hole. */
    private fun assertTiles(area: PxRect, parts: List<PxRect>, what: String) {
        parts.forEachIndexed { i, a ->
            assertWithMessage(what).that(a.width > 0 && a.height > 0).isTrue()
            assertWithMessage(what).that(a.left >= area.left && a.right <= area.right).isTrue()
            assertWithMessage(what).that(a.top >= area.top && a.bottom <= area.bottom).isTrue()
            parts.drop(i + 1).forEach { b ->
                assertWithMessage("$what: $a over $b")
                    .that(a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom).isFalse()
            }
        }
        assertWithMessage(what).that(parts.sumOf { it.width * it.height }).isEqualTo(area.width * area.height)
    }

    @Test
    fun `single cells without a gap tile the area`() {
        for (area in areas) for (grid in Grid.entries) {
            val cells = (1..grid.rows).flatMap { r -> (1..grid.cols).map { c -> grid.toPx(CellRect(c, r, 1, 1), area, 0) } }
            assertTiles(area, cells, "$grid $area")
        }
    }

    @Test
    fun `cards and what is left between them tile the area, for every preset`() {
        for (area in areas) for (grid in Grid.entries) for (gap in listOf(0, 7, 12, 17)) for (p in Preset.entries) {
            val cards = p.layout[grid]
            val all = cards.values.map { grid.toPx(it, area, gap) }
            assertTiles(area, all + area.without(all), "$p $grid $area gap $gap")
            val windows = cards.filterKeys { it is AppCardId }.values.map { grid.toPx(it, area, gap) }
            assertTiles(area, windows + area.without(windows), "windows of $p $grid $area gap $gap")
        }
    }

    @Test
    fun `a card over the whole grid is the area, and neighbours are exactly one gap apart`() {
        for (area in areas) for (grid in Grid.entries) {
            assertThat(grid.toPx(grid.whole, area, 12)).isEqualTo(area)
            for (c in 1 until grid.cols) {
                val a = grid.toPx(CellRect(c, 1, 1, 1), area, 12)
                val b = grid.toPx(CellRect(c + 1, 1, 1, 1), area, 12)
                assertThat(b.left - a.right).isEqualTo(12)
            }
        }
    }

    @Test
    fun `what is left needs few rectangles`() {
        val area = PxRect(0, 0, 100, 100)
        assertThat(area.without(emptyList())).containsExactly(area)
        assertThat(area.without(listOf(area))).isEmpty()
        assertThat(area.without(listOf(PxRect(10, 10, 90, 90)))).hasSize(4)
        // Holes that touch, overlap or go past the area.
        assertThat(area.without(listOf(PxRect(0, 0, 60, 50), PxRect(50, 0, 200, 50)))).containsExactly(PxRect(0, 50, 100, 100))
    }

    @Test
    fun `bounds and overlap`() {
        assertThat(CellRect(5, 12, 2, 1).isInside(Grid.PORTRAIT)).isTrue()
        assertThat(CellRect(6, 12, 2, 1).isInside(Grid.PORTRAIT)).isFalse()
        assertThat(CellRect(0, 1, 2, 1).isInside(Grid.PORTRAIT)).isFalse()
        assertThat(CellRect(1, 1, 0, 1).isInside(Grid.PORTRAIT)).isFalse()
        assertThat(CellRect(2, 1, Int.MAX_VALUE, 1).isInside(Grid.PORTRAIT)).isFalse()
        assertThat(CellRect(1, 1, 2, 2).overlaps(CellRect(3, 1, 2, 2))).isFalse()
        assertThat(CellRect(1, 1, 2, 2).overlaps(CellRect(2, 2, 2, 2))).isTrue()
    }
}
