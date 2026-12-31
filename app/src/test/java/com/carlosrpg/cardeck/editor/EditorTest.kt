package com.carlosrpg.cardeck.editor

import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CardId
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DragKind
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Refusal
import com.carlosrpg.cardeck.model.freeName
import com.carlosrpg.cardeck.model.isValid
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.random.Random
import org.junit.jupiter.api.Test

class EditorTest {
    private val config = DeckConfig()
    private fun blank(config: DeckConfig = this.config) = Editor.of(config, 1, Grid.PORTRAIT, "Novo", blank = true)

    @Test
    fun `undo takes back one change at a time, and a touch that moved nothing is none`() {
        val start = Editor.of(config, 0, Grid.PORTRAIT, "Meu", blank = false)
        val id = start.draft.cards.keys.last()
        assertThat(start.down(id, DragKind.MOVE, 1f, 1f).up().past).isEmpty()
        val one = start.remove(id)
        val two = one.remove(one.draft.cards.keys.last())
        assertThat(two.undo().drafts).isEqualTo(one.drafts)
        assertThat(two.undo().undo().drafts).isEqualTo(start.drafts)
        assertThat(start.undo()).isEqualTo(start)
        assertThat(two.uses(id)).isTrue()
    }

    @Test
    fun `undo of a drag puts the card where the drag began`() {
        val start = blank().add(BuiltinCard.CLOCK)
        val from = start.draft.cards.getValue(BuiltinCard.CLOCK)
        val moved = start.down(BuiltinCard.CLOCK, DragKind.MOVE, 0f, 0f).move(0f, 2f).move(0f, 5f).up()
        assertThat(moved.draft.cards.getValue(BuiltinCard.CLOCK).row).isEqualTo(from.row + 5)
        assertThat(moved.undo().draft.cards).isEqualTo(start.draft.cards)
    }

    @Test
    fun `the other orientation of a new layout follows the drawn one until it is touched`() {
        for (side in DriverSide.entries) {
            val config = config.copy(driverSide = side)
            val one = blank(config).add(BuiltinCard.CLOCK)
            val seen = one.turn(config, Grid.LANDSCAPE).turn(config, Grid.PORTRAIT)
            assertThat(seen.draft).isEqualTo(one.draft)
            val two = seen.add(BuiltinCard.MEDIA).turn(config, Grid.LANDSCAPE)
            assertThat(two.draft.cards.keys).containsExactly(BuiltinCard.CLOCK, BuiltinCard.MEDIA)
            // What is shown is what a save without looking would have made.
            val saved = seen.add(BuiltinCard.MEDIA).save(config).value
            assertThat(saved.cards(saved.currentLayout, Grid.LANDSCAPE)).isEqualTo(two.draft.cards)
            // Touched: it is its own.
            val own = two.remove(BuiltinCard.CLOCK).turn(config, Grid.PORTRAIT)
            assertThat(own.turn(config, Grid.LANDSCAPE).draft.cards.keys).containsExactly(BuiltinCard.MEDIA)
        }
    }

    @Test
    fun `both orientations are saved in one layout`() {
        val editor = Editor.of(config, 0, Grid.PORTRAIT, "Meu", blank = false).let { it.remove(it.draft.cards.keys.last()) }
            .turn(config, Grid.LANDSCAPE).let { it.remove(it.draft.cards.keys.last()) }
        val saved = editor.save(config).value
        assertThat(saved.layouts).hasSize(1)
        val layout = saved.layouts.single()
        assertThat(layout.portrait).isEqualTo(editor.drafts.getValue(Grid.PORTRAIT).cards)
        assertThat(layout.landscape).isEqualTo(editor.drafts.getValue(Grid.LANDSCAPE).cards)
        assertThat(saved.active[0]).isEqualTo(layout.id)
        assertThat(blank().save(config).refusal).isEqualTo(Refusal.EMPTY_LAYOUT)
    }

    @Test
    fun `whatever is done, what is saved is valid and undo goes back to the start`() {
        val r = Random(11)
        repeat(200) {
            val config = config.copy(driverSide = DriverSide.entries.random(r))
            val start = Editor.of(config, r.nextInt(3), Grid.entries.random(r), "Meu", r.nextBoolean())
            var editor = start
            repeat(20) {
                val grid = editor.grid
                fun x() = r.nextFloat() * (grid.cols + 1)
                fun y() = r.nextFloat() * (grid.rows + 1)
                val card: CardId? = editor.draft.cards.keys.randomOrNull(r)
                editor = when (r.nextInt(6)) {
                    0 -> editor.add((BuiltinCard.entries + AppCardId.NAV + AppCardId.VIDEO).random(r))
                    1 -> card?.let(editor::remove) ?: editor
                    2 -> editor.turn(config, grid.other)
                    3 -> editor.undo()
                    else -> card?.let { editor.down(it, DragKind.entries.random(r), x(), y()).move(x(), y()).move(x(), y()) }
                        ?.let { if (r.nextInt(5) == 0) it.cancelDrag() else it.up() } ?: editor
                }
                editor.drafts.values.forEach { d -> assertThat(d.cards.isEmpty() || d.cards.isValid(d.grid)).isTrue() }
            }
            val saved = editor.save(config)
            if (saved.refusal == null) assertWithMessage("$editor").that(saved.value.layouts.all { it.isValid }).isTrue()
            else assertThat(saved.value).isEqualTo(config)
        }
    }

    @Test
    fun `the presets come back, and what the user made stays`() {
        val mine = blank().add(BuiltinCard.CLOCK).save(config).value.saveAppCard(null, "Meus", listOf("a.b")).value
            .saveAppCard(AppCardId.NAV.id, "Outro", listOf("c.d")).value
        val back = mine.restorePresets()
        assertThat(back.active).isEqualTo(config.active)
        assertThat(back.layouts).isEqualTo(mine.layouts)
        assertThat(back.appCard(AppCardId.NAV)).isEqualTo(config.appCard(AppCardId.NAV))
        assertThat(back.appCards.last().name).isEqualTo("Meus")
    }

    @Test
    fun `only an app card that no layout has can be deleted`() {
        val made = config.saveAppCard(null, "Meus", listOf("a.b")).value
        val id = AppCardId(made.appCards.last().id)
        assertThat(made.deleteAppCard(id).appCards).isEqualTo(config.appCards)
        val used = blank(made).add(id).save(made).value
        assertThat(used.deleteAppCard(id)).isEqualTo(used)
        assertThat(config.deleteAppCard(AppCardId.NAV)).isEqualTo(config)
    }

    @Test
    fun `a name that is taken gets a number`() {
        assertThat(freeName("Meu", listOf(null, "Outro"))).isEqualTo("Meu")
        assertThat(freeName("Meu", listOf("Meu", "Meu 2"))).isEqualTo("Meu 3")
    }

    @Test
    fun `an own layout is saved where it is, and nothing else changes`() {
        val r = Random(5)
        for (side in DriverSide.entries) {
            // Only the first copy has a place in the dock, and it is not the one that is shown.
            val config = config.copy(driverSide = side).duplicate("duo", "Um").duplicate("painel", "Dois").duplicate("navegar", "Tres")
                .run { assign(1, layouts[0].id) }.copy(selected = 2)
            for (own in config.layouts) for (grid in Grid.entries) {
                val start = Editor.ofOwn(config, own.id, grid)!!
                assertThat(start.adding).isFalse()
                assertThat(start.save(config).value).isEqualTo(config)
                val one = start.remove(start.draft.cards.keys.random(r))
                val both = one.turn(config, grid.other).let { it.remove(it.draft.cards.keys.random(r)) }
                for (editor in listOf(one, both)) {
                    val saved = editor.save(config).value
                    val changed = saved.layouts.single { it.id == own.id }
                    assertThat(saved).isEqualTo(config.copy(layouts = config.layouts.map { if (it.id == own.id) changed else it }))
                    assertThat(changed.name).isEqualTo(own.name)
                    for (g in Grid.entries) assertThat(saved.cards(changed, g)).isEqualTo(editor.drafts.getValue(g).cards)
                }
                val none = start.draft.cards.keys.fold(start) { e, id -> e.remove(id) }.save(config)
                assertThat(none.refusal).isEqualTo(Refusal.EMPTY_LAYOUT)
                assertThat(none.value).isEqualTo(config)
            }
        }
        assertThat(Editor.ofOwn(config, "duo", Grid.PORTRAIT)).isNull()
        assertThat(Editor.ofOwn(config, "gone", Grid.PORTRAIT)).isNull()
    }
}
