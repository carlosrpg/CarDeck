package com.carlosrpg.cardeck.model

import com.carlosrpg.cardeck.model.BuiltinCard.ASSIST
import com.carlosrpg.cardeck.model.BuiltinCard.CLIMATE
import com.carlosrpg.cardeck.model.BuiltinCard.CLOCK
import com.carlosrpg.cardeck.model.BuiltinCard.MEDIA
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.random.Random
import org.junit.jupiter.api.Test

class LayoutDraftTest {
    private val nav = AppCardId.NAV

    private fun draft(vararg cards: Pair<CardId, CellRect>) = LayoutDraft(null, Grid.PORTRAIT, mapOf(*cards))

    @Test
    fun `a card moves in whole cells and stays inside the grid`() {
        val d = draft(CLOCK to CellRect(1, 1, 2, 3)).down(CLOCK, DragKind.MOVE, 0.5f, 0.5f)
        assertThat(d.move(0.9f, 0.9f).cards[CLOCK]).isEqualTo(CellRect(1, 1, 2, 3))
        assertThat(d.move(2.6f, 1.6f).cards[CLOCK]).isEqualTo(CellRect(3, 2, 2, 3))
        assertThat(d.move(99f, 99f).cards[CLOCK]).isEqualTo(CellRect(5, 10, 2, 3))
        assertThat(d.move(-99f, -99f).cards[CLOCK]).isEqualTo(CellRect(1, 1, 2, 3))
        val end = d.move(2.6f, 1.6f).up()
        assertThat(end.refusal).isNull()
        assertThat(end.value.drag).isNull()
        assertThat(end.value.isChanged).isTrue()
    }

    @Test
    fun `resizing stops at the grid, the smallest size and the neighbours`() {
        val d = draft(CLIMATE to CellRect(1, 1, 3, 4), CLOCK to CellRect(4, 1, 2, 3)).down(CLIMATE, DragKind.RESIZE, 3f, 4f)
        assertThat(d.move(2f, 3f).cards[CLIMATE]).isEqualTo(CellRect(1, 1, 2, 3))
        assertThat(d.move(1f, 1f).cards[CLIMATE]).isEqualTo(CellRect(1, 1, 3, 4))
        assertThat(d.move(3f, 99f).cards[CLIMATE]).isEqualTo(CellRect(1, 1, 3, 12))
        val blocked = d.move(4.5f, 1.5f)
        assertThat(blocked.cards).isEqualTo(d.cards)
        assertWithMessage("resizing over a card is not a swap").that(blocked.drag!!.over).isNull()
    }

    @Test
    fun `a drop on another card swaps the two`() {
        val d = draft(CLIMATE to CellRect(1, 1, 3, 4), CLOCK to CellRect(1, 9, 3, 3)).down(CLIMATE, DragKind.MOVE, 1f, 1f)
        // It passes over free space first: what counts is where the drag began.
        val over = d.move(1f, 4f).move(1f, 9.5f)
        assertThat(over.cards[CLIMATE]).isEqualTo(CellRect(1, 4, 3, 4))
        assertThat(over.drag!!.over).isEqualTo(CLOCK)
        val end = over.up()
        assertThat(end.refusal).isNull()
        assertThat(end.value.cards).containsExactly(CLIMATE, CellRect(1, 9, 3, 3), CLOCK, CellRect(1, 1, 3, 4))
    }

    @Test
    fun `a swap that does not fit is refused and the card goes back`() {
        val d = draft(nav to CellRect(1, 1, 6, 6), MEDIA to CellRect(1, 12, 6, 1)).down(MEDIA, DragKind.MOVE, 1f, 11.5f)
        val end = d.move(1f, 8f).move(1f, 3f).up()
        assertThat(end.refusal).isEqualTo(Refusal.SWAP_DOES_NOT_FIT)
        assertThat(end.value.cards).isEqualTo(d.cards)
        assertThat(end.value.isChanged).isFalse()
    }

    @Test
    fun `what a drop would do is what it does`() {
        val r = Random(7)
        repeat(300) {
            val grid = Grid.entries.random(r)
            val cards = Preset.entries.random(r).layout[grid]
            val (id, from) = cards.entries.random(r)
            val x = from.col - .5f
            val y = from.row - .5f
            val held = LayoutDraft(null, grid, cards).down(id, DragKind.entries.random(r), x, y)
                .move(r.nextFloat() * grid.cols, r.nextFloat() * grid.rows)
            val end = held.up()
            assertThat(held.drop == Drop.SWAP).isEqualTo(held.drag!!.over != null && end.refusal == null)
            if (held.drop == Drop.FREE) assertThat(end.value.cards[id]).isEqualTo(held.drag.at)
            if (held.drop == Drop.BLOCKED && held.drag.over != null) assertThat(end.value.cards).isEqualTo(cards)
        }
    }

    @Test
    fun `leaving the other card before letting go is not a swap`() {
        val d = draft(CLIMATE to CellRect(1, 1, 3, 4), CLOCK to CellRect(1, 9, 3, 3)).down(CLIMATE, DragKind.MOVE, 1f, 1f)
        val end = d.move(1f, 9.5f).move(4f, 1f).up()
        assertThat(end.value.cards).containsExactly(CLIMATE, CellRect(4, 1, 3, 4), CLOCK, CellRect(1, 9, 3, 3))
        assertThat(d.move(4f, 1f).cancelDrag()).isEqualTo(d.copy(drag = null))
    }

    @Test
    fun `adding takes the first free spot with the largest size that fits`() {
        val d = draft(nav to CellRect(1, 1, 6, 6), CLIMATE to CellRect(1, 7, 3, 4))
        assertThat(d.add(CLOCK).value.cards[CLOCK]).isEqualTo(CellRect(4, 7, 3, 3))
        assertThat(d.add(MEDIA).value.cards[MEDIA]).isEqualTo(CellRect(1, 11, 6, 2))
        assertWithMessage("already there").that(d.add(CLIMATE)).isEqualTo(Edit(d))
    }

    @Test
    fun `adding without space is refused, and removing makes space`() {
        val d = draft(nav to CellRect(1, 1, 6, 10))
        assertThat(d.add(ASSIST)).isEqualTo(Edit(d, Refusal.NO_FREE_SPACE))
        assertThat(d.remove(nav).add(ASSIST).refusal).isNull()
    }

    @Test
    fun `a drag on a card that is not there does nothing`() {
        val d = draft(nav to CellRect(1, 1, 6, 10))
        assertThat(d.down(CLOCK, DragKind.MOVE, 1f, 1f).move(3f, 3f).up()).isEqualTo(Edit(d))
    }

    @Test
    fun `positions that are not numbers are ignored`() {
        val d = draft(CLOCK to CellRect(1, 1, 2, 3))
        val held = d.down(CLOCK, DragKind.MOVE, 0f, 0f)
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertThat(d.down(CLOCK, DragKind.MOVE, bad, 1f)).isEqualTo(d)
            assertThat(held.move(bad, 1f)).isEqualTo(held)
            assertThat(held.move(1f, bad)).isEqualTo(held)
        }
    }

    @Test
    fun `no sequence of gestures leaves an invalid layout`() {
        val random = Random(7)
        for (grid in Grid.entries) for (p in Preset.entries) {
            var d = DeckConfig().edit(p.id, grid)!!
            val ids = BuiltinCard.entries + nav + AppCardId.VIDEO
            fun x() = random.nextFloat() * (grid.cols + 2) - 1
            fun y() = random.nextFloat() * (grid.rows + 2) - 1
            repeat(3000) {
                d = when (random.nextInt(12)) {
                    0 -> d.add(ids.random(random)).value
                    1 -> if (d.cards.size > 1) d.remove(d.cards.keys.random(random)) else d
                    2, 3 -> d.up().value
                    4 -> d.cancelDrag()
                    5, 6, 7 -> d.down(d.cards.keys.random(random), DragKind.entries.random(random), x(), y())
                    else -> d.move(x(), y())
                }
                assertWithMessage("$p $grid step $it: ${d.cards}").that(d.cards.isValid(grid)).isTrue()
            }
        }
    }
}
