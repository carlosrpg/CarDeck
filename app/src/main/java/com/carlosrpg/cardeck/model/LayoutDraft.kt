package com.carlosrpg.cardeck.model

import kotlin.math.floor
import kotlin.math.roundToInt

/** Why an edit was not done; the UI has a sentence for each. */
enum class Refusal { SWAP_DOES_NOT_FIT, NO_FREE_SPACE, EMPTY_LAYOUT, NO_APPS }

/** [value] is always usable: after a refusal it is what remains. [leftOut]: done, but without these cards ([DeckConfig.save]). */
data class Edit<T>(val value: T, val refusal: Refusal? = null, val leftOut: Set<CardId> = emptySet())

enum class DragKind { MOVE, RESIZE }

/** What letting go would do. [BLOCKED]: the card goes back to its last good place, or where it came from when it is over another. */
enum class Drop { FREE, SWAP, BLOCKED }

/**
 * A finger on a card. [from] is where the card was, [at] the cells that the finger has it over, free or not; [over] is the card it would
 * change places with if let go now.
 */
data class CardDrag(
    val id: CardId, val kind: DragKind, val x: Float, val y: Float, val from: CellRect, val at: CellRect = from, val over: CardId? = null,
)

/**
 * One orientation of a layout being edited, in the coordinates the user sees. From [DeckConfig.edit] or [DeckConfig.newLayout];
 * [DeckConfig.save] keeps it. Pointer positions are in cells from the top left of the grid: pixels / cell width, pixels / cell height.
 * One that is not a number (the grid not measured yet, so a division by zero) is ignored.
 */
data class LayoutDraft(
    val sourceId: String?,
    val grid: Grid,
    val cards: Cards,
    val drag: CardDrag? = null,
    val original: Cards = cards,
) {
    val isChanged get() = cards != original

    /** Null: no finger is on a card. */
    val drop: Drop? get() {
        val g = drag ?: return null
        val over = g.over ?: return if (cards[g.id] == g.at) Drop.FREE else Drop.BLOCKED
        return if (g.id.fits(cards.getValue(over), grid) && over.fits(g.from, grid)) Drop.SWAP else Drop.BLOCKED
    }

    /** Where [add] would put it; null: there is no space. */
    fun spotFor(id: CardId) = cards.freeSpot(id.sizes(grid), grid)

    fun down(id: CardId, kind: DragKind, x: Float, y: Float): LayoutDraft =
        cards[id]?.takeIf { x.isFinite() && y.isFinite() }?.let { copy(drag = CardDrag(id, kind, x, y, it)) } ?: this

    /** The card follows in whole cells while the place is free and large enough; otherwise it stays at the last good one. */
    fun move(x: Float, y: Float): LayoutDraft {
        val g = drag?.takeIf { x.isFinite() && y.isFinite() } ?: return this
        val f = g.from
        val dx = (x - g.x).roundToInt()
        val dy = (y - g.y).roundToInt()
        val r = when (g.kind) {
            DragKind.MOVE -> f.copy(
                col = (f.col + dx).coerceIn(1, grid.cols + 1 - f.cols),
                row = (f.row + dy).coerceIn(1, grid.rows + 1 - f.rows),
            )
            DragKind.RESIZE -> f.copy(
                cols = (f.cols + dx).coerceIn(1, grid.cols + 1 - f.col),
                rows = (f.rows + dy).coerceIn(1, grid.rows + 1 - f.row),
            )
        }
        val others = cards - g.id
        if (g.id.fits(r, grid) && others.values.none(r::overlaps)) {
            return copy(cards = cards + (g.id to r), drag = g.copy(at = r, over = null))
        }
        val cell = CellRect(floor(x).toInt() + 1, floor(y).toInt() + 1, 1, 1)
        val over = if (g.kind == DragKind.MOVE) others.entries.find { it.value.overlaps(cell) }?.key else null
        return copy(drag = g.copy(at = r, over = over))
    }

    /** Let go. Over another card the two change places, or the dragged one goes back when either does not fit. */
    fun up(): Edit<LayoutDraft> {
        val g = drag ?: return Edit(this)
        val over = g.over ?: return Edit(copy(drag = null))
        val target = cards.getValue(over)
        if (drop != Drop.SWAP) {
            return Edit(copy(cards = cards + (g.id to g.from), drag = null), Refusal.SWAP_DOES_NOT_FIT)
        }
        return Edit(copy(cards = cards + (g.id to target) + (over to g.from), drag = null))
    }

    /** The finger was taken away by the system: as if it had never been there. */
    fun cancelDrag() = drag?.let { copy(cards = cards + (it.id to it.from), drag = null) } ?: this

    fun add(id: CardId): Edit<LayoutDraft> {
        if (id in cards) return Edit(this)
        val spot = spotFor(id) ?: return Edit(this, Refusal.NO_FREE_SPACE)
        return Edit(copy(cards = cards + (id to spot), drag = null))
    }

    fun remove(id: CardId) = copy(cards = cards - id, drag = null)
}
