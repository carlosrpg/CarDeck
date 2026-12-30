package com.carlosrpg.cardeck.model

import com.carlosrpg.cardeck.model.BuiltinCard.CLIMATE
import com.carlosrpg.cardeck.model.BuiltinCard.CLOCK
import com.carlosrpg.cardeck.model.BuiltinCard.MEDIA
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class DeckConfigTest {
    private val config = DeckConfig()

    private fun DeckConfig.saved(source: String, slot: Int, name: String = "Mine", change: (LayoutDraft) -> LayoutDraft = { it }) =
        save(change(edit(source, Grid.PORTRAIT)!!), slot, name).value

    @Test
    fun `next and previous wrap`() {
        assertThat(config.currentLayout.id).isEqualTo("duo")
        assertThat(config.turn(1).currentLayout.id).isEqualTo("navegar")
        assertThat(config.turn(-1).currentLayout.id).isEqualTo("painel")
        assertThat(config.turn(1).turn(1).turn(1)).isEqualTo(config)
    }

    @Test
    fun `assigning a layout that is already active swaps the two`() {
        assertThat(config.assign(0, "cinema").active).containsExactly("cinema", "navegar", "painel").inOrder()
        assertThat(config.assign(0, "painel").active).containsExactly("painel", "navegar", "duo").inOrder()
        assertThat(config.assign(0, "duo")).isEqualTo(config)
        assertThat(config.assign(0, "gone")).isEqualTo(config)
    }

    @Test
    fun `editing a preset saves a copy and shows it`() {
        val after = config.saved("navegar", 1) { it.remove(CLOCK) }
        assertThat(after.layouts).hasSize(1)
        val mine = after.layouts.single()
        assertThat(mine.name).isEqualTo("Mine")
        assertThat(mine.portrait).isEqualTo(Preset.NAVEGAR.layout.portrait - CLOCK)
        assertWithMessage("the other orientation is the preset's").that(mine.landscape).isEqualTo(Preset.NAVEGAR.layout.landscape)
        assertThat(after.active).containsExactly("duo", mine.id, "painel").inOrder()
        assertThat(after.currentLayout).isEqualTo(mine)
    }

    @Test
    fun `editing an own layout changes it in place`() {
        val first = config.saved("navegar", 1)
        val id = first.layouts.single().id
        val again = first.saved(id, 1, "ignored") { it.remove(CLOCK) }
        assertThat(again.layouts).hasSize(1)
        assertThat(again.layouts.single().name).isEqualTo("Mine")
        assertThat(again.layouts.single().portrait).doesNotContainKey(CLOCK)
        assertThat(again.active).isEqualTo(first.active)
    }

    @Test
    fun `a new layout needs a card, and gets its other orientation`() {
        val empty = config.newLayout(Grid.PORTRAIT)
        assertThat(config.save(empty, 0, "x")).isEqualTo(Edit(config, Refusal.EMPTY_LAYOUT))
        val after = config.save(empty.add(MEDIA).value.add(AppCardId.NAV).value, 2, "x").value
        assertThat(after.layouts.single().isValid).isTrue()
        assertThat(after.layouts.single().landscape.keys).containsExactly(MEDIA, AppCardId.NAV)
        assertThat(after.selected).isEqualTo(2)
    }

    @Test
    fun `with the driver on the right the editor shows the mirrored cards and saves what was drawn`() {
        val right = config.copy(driverSide = DriverSide.RIGHT)
        val draft = right.edit("coluna", Grid.LANDSCAPE)!!
        assertThat(draft.cards[AppCardId.NAV]).isEqualTo(CellRect(1, 1, 10, 6))
        val after = right.save(draft.remove(CLIMATE), 0, "x").value
        assertThat(after.cards(after.currentLayout, Grid.LANDSCAPE)).isEqualTo(draft.cards - CLIMATE)
        assertThat(after.layouts.single().landscape).isEqualTo(Preset.COLUNA.layout.landscape - CLIMATE)
    }

    @Test
    fun `duplicate, rename and delete`() {
        val two = config.duplicate("duo", "A").duplicate("u1", "B")
        assertThat(two.layouts.map { it.id to it.name }).containsExactly("u1" to "A", "u2" to "B").inOrder()
        assertThat(two.active).isEqualTo(config.active)
        assertThat(two.rename("u2", "  C ").layout("u2")!!.name).isEqualTo("C")
        assertThat(two.rename("u2", " ")).isEqualTo(two)
        assertThat(two.rename("duo", "x")).isEqualTo(two)
        assertThat(two.delete("duo")).isEqualTo(two)
        // An id that is free again is used again, never one in use.
        assertThat(two.delete("u1").duplicate("duo", "D").layouts.map { it.id }).containsExactly("u2", "u1").inOrder()
    }

    @Test
    fun `deleting an active layout gives its place to a preset that is not active`() {
        val c = config.saved("duo", 1)
        val after = c.delete(c.layouts.single().id)
        assertThat(after.layouts).isEmpty()
        assertThat(after.active).containsExactly("duo", "mini", "painel").inOrder()
    }

    @Test
    fun `an app card is one definition for every layout`() {
        assertThat(config.saveAppCard(null, "x", emptyList(), false)).isEqualTo(Edit(config, Refusal.NO_APPS))
        val made = config.saveAppCard(null, " Talk ", listOf("a", "b", "a"), false).value
        assertThat(made.appCards.last()).isEqualTo(AppCard("c1", "Talk", listOf("a", "b")))
        val chosen = made.chooseApp("c1", "b")
        assertThat(chosen.appCard(AppCardId("c1"))!!.chosen).isEqualTo("b")
        assertThat(chosen.chooseApp("c1", "z")).isEqualTo(chosen)
        val changed = chosen.saveAppCard("c1", "", listOf("v"), true).value
        assertThat(changed.appCards).hasSize(3)
        assertThat(changed.appCards.last()).isEqualTo(AppCard("c1", null, listOf("v"), video = true))
        assertThat(changed.isVideoApp("v")).isTrue()
        assertThat(changed.isVideoApp("com.waze")).isFalse()
    }

    @Test
    fun `an action already on the rail swaps places`() {
        assertThat(config.chooseQuick(0, BuiltinAction.MESSAGES).quick).containsExactly(
            BuiltinAction.MESSAGES, BuiltinAction.FILES, BuiltinAction.ANDROID_AUTO, BuiltinAction.CARPLAY, BuiltinAction.CLUSTER,
        ).inOrder()
        assertThat(config.chooseQuick(1, OpenApp("a")).quick[1]).isEqualTo(OpenApp("a"))
    }
}
