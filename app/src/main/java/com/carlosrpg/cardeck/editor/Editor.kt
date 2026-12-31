package com.carlosrpg.cardeck.editor

import com.carlosrpg.cardeck.model.CardId
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DragKind
import com.carlosrpg.cardeck.model.Edit
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.LayoutDraft
import com.carlosrpg.cardeck.model.Refusal
import com.carlosrpg.cardeck.model.isValid

/** What the bar says about the last thing done. */
sealed interface Hint {
    data class Refused(val why: Refusal) : Hint
    data class Added(val card: CardId) : Hint

    /** Found no space on the other orientation. */
    data class LeftOut(val cards: Set<CardId>) : Hint
}

/**
 * The layout that is being changed, in both orientations; [grid] is the one on the screen. Nothing of it is in the configuration until
 * [save]. [slot]: the place of the dock it is for; null: one of the user's own, which stays where it is. [past]: what [undo] goes back to,
 * the last one at the end. [adding]: the cards to choose from are over it.
 */
data class Editor(
    val slot: Int?, val newName: String, val grid: Grid, val drafts: Map<Grid, LayoutDraft>, val past: List<Past> = emptyList(),
    val adding: Boolean = false, val hint: Hint? = null,
) {
    data class Past(val grid: Grid, val drafts: Map<Grid, LayoutDraft>)

    val draft get() = drafts.getValue(grid)
    private val isNew get() = draft.sourceId == null
    val isChanged get() = drafts.values.any { it.isChanged }

    /** Also what [undo] would bring back. */
    fun uses(card: CardId) = (past.map { it.drafts } + drafts).any { d -> d.values.any { card in it.cards } }

    fun down(id: CardId, kind: DragKind, x: Float, y: Float) = with(draft.down(id, kind, x, y)).copy(hint = null)
    fun move(x: Float, y: Float) = with(draft.move(x, y))
    fun cancelDrag() = with(draft.cancelDrag())

    fun up(): Editor {
        val drag = draft.drag ?: return this
        // Only the card under the finger has moved since.
        val before = draft.copy(cards = draft.cards + (drag.id to drag.from), drag = null)
        val after = draft.up()
        val done = with(after.value).copy(hint = after.refusal?.let(Hint::Refused))
        return if (after.value.cards == before.cards) done else done.copy(past = with(before).asPast())
    }

    fun add(id: CardId): Editor {
        val added = draft.cancelDrag().add(id)
        if (added.refusal != null) return copy(adding = false, hint = Hint.Refused(added.refusal))
        return changed(added.value).copy(adding = false, hint = Hint.Added(id))
    }

    fun remove(id: CardId) = changed(draft.cancelDrag().remove(id)).copy(hint = null)

    fun undo(): Editor {
        val last = past.lastOrNull() ?: return this
        return copy(grid = last.grid, drafts = last.drafts, past = past.dropLast(1), hint = null)
    }

    /**
     * To the orientation [to]. The one of a new layout that the user has not touched is arranged from the other, again each time; one of a
     * layout that exists is its own.
     */
    fun turn(config: DeckConfig, to: Grid): Editor {
        val still = cancelDrag()
        if (to == grid) return still
        val own = still.drafts[to]?.takeIf { !isNew || it.isChanged }
        val arranged = if (own == null) config.arranged(still.draft) else Edit(own)
        return still.copy(
            grid = to, drafts = still.drafts + (to to arranged.value), hint = arranged.leftOut.ifEmpty { null }?.let(Hint::LeftOut),
        )
    }

    /**
     * [config] with the layout in its place, shown; without a [slot] the dock does not change. Refused when an orientation that was touched
     * has no card left.
     */
    fun save(config: DeckConfig): Edit<DeckConfig> {
        val drawn = drafts.values.map { it.cancelDrag() }.filter { it.isChanged }
        if (drawn.any { !it.cards.isValid(it.grid) } || drawn.isEmpty() && isNew) return Edit(config, Refusal.EMPTY_LAYOUT)
        if (drawn.isEmpty()) return Edit(if (slot == null) config else config.copy(selected = slot))
        // The first makes the layout, if it is not the user's yet; the other goes into it.
        val place = slot ?: config.selected
        val first = config.save(drawn.first(), place, newName).value
        val id = first.active[place]
        val saved = drawn.drop(1).fold(first) { c, other -> c.save(other.copy(sourceId = id), place, newName).value }
        return Edit(if (slot == null) config.copy(layouts = saved.layouts) else saved)
    }

    /** The cards that [save] will leave out of the orientation that was never looked at. */
    fun leftOut(config: DeckConfig): Set<CardId> =
        if (isNew && drafts[grid.other]?.isChanged != true) config.arranged(draft).leftOut else emptySet()

    private fun with(draft: LayoutDraft) = copy(drafts = drafts + (draft.grid to draft))
    private fun asPast() = past + Past(grid, drafts)
    private fun changed(after: LayoutDraft) = with(after).copy(past = with(draft.cancelDrag()).asPast())

    companion object {
        /** The layout in place [slot] of the dock, or a [blank] one for that place, which begins with the choice of a card. */
        fun of(config: DeckConfig, slot: Int, grid: Grid, newName: String, blank: Boolean): Editor {
            val drafts = if (blank) mapOf(grid to config.newLayout(grid)) else {
                Grid.entries.associateWith { config.edit(config.active[slot], it) ?: config.newLayout(it) }
            }
            return Editor(slot, newName, grid, drafts, adding = blank)
        }

        /** The user's own layout [id], in the dock or not; null: there is none. */
        fun ofOwn(config: DeckConfig, id: String, grid: Grid): Editor? {
            if (config.layouts.none { it.id == id }) return null
            return Editor(null, "", grid, Grid.entries.associateWith { config.edit(id, it)!! })
        }
    }
}
