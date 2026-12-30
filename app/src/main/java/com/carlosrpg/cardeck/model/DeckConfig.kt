package com.carlosrpg.cardeck.model

enum class Skin { AURORA, CHRONO, HORIZON, TRAIL, MATRIX, BLOCKS }
enum class ThemeMode { DARK, LIGHT, AUTO }
enum class DriverSide { LEFT, RIGHT }
enum class ClusterView { CAR, WAZE, GOOGLE_MAPS, WIDGETS }

/**
 * Everything the user has set. Change plain settings with `copy`; use the functions below for layouts, app cards and the rail, which
 * keep it valid: [active] is always three different layouts that exist, [quick] five different actions.
 */
data class DeckConfig(
    /** The user's own; the presets are not here. */
    val layouts: List<Layout> = emptyList(),
    val appCards: List<AppCard> = AppCard.DEFAULTS,
    val active: List<String> = listOf(Preset.DUO.id, Preset.NAVEGAR.id, Preset.PAINEL.id),
    /** Index in [active]. */
    val selected: Int = 0,
    val quick: List<QuickAction> = QuickAction.DEFAULTS,
    val skin: Skin = Skin.AURORA,
    val mode: ThemeMode = ThemeMode.DARK,
    val driverSide: DriverSide = DriverSide.LEFT,
    val videoWarning: Boolean = true,
    val answerHome: Boolean = true,
    val startWithCar: Boolean = false,
    val cluster: ClusterView = ClusterView.CAR,
    val clusterWidgets: Boolean = true,
) {
    val allLayouts get() = Preset.entries.map { it.layout } + layouts
    val currentLayout get() = layout(active[selected]) ?: Preset.DUO.layout

    fun layout(id: String) = allLayouts.find { it.id == id }
    fun appCard(id: AppCardId) = appCards.find { it.id == id.id }

    /** Also for an app opened in the centre area, outside any card. */
    fun isVideoApp(packageName: String) = appCards.any { it.video && packageName in it.apps }

    /** The cards as shown, with the driver's side applied. */
    fun cards(layout: Layout, grid: Grid): Cards = layout[grid].forDriver(grid)

    // Its own inverse, so it also takes what the user drew back to the stored form.
    private fun Cards.forDriver(grid: Grid) = if (driverSide == DriverSide.RIGHT) mirrored(grid) else this

    // Active layouts

    /** [by] 1: the next layout, -1: the previous one; wraps around. */
    fun turn(by: Int) = copy(selected = (selected + by).mod(active.size))

    /** Puts a layout in one of the three places; if it is already in another, the two change places. */
    fun assign(slot: Int, id: String) = if (layout(id) == null) this else copy(active = active.withSwap(slot, id))

    // Saved layouts

    fun edit(id: String, grid: Grid): LayoutDraft? = layout(id)?.let { LayoutDraft(id, grid, cards(it, grid)) }
    fun newLayout(grid: Grid) = LayoutDraft(null, grid, emptyMap())

    /**
     * Keeps [draft], puts it in place [slot] and shows it. An edited preset or a new layout becomes a new layout called [newName].
     * An orientation that has no cards yet is arranged from the one just drawn.
     */
    fun save(draft: LayoutDraft, slot: Int, newName: String): Edit<DeckConfig> {
        if (draft.cards.isEmpty()) return Edit(this, Refusal.EMPTY_LAYOUT)
        val source = draft.sourceId?.let(::layout)
        val own = source?.takeIf { it in layouts } ?: Layout(newId("u", layouts.map { it.id }), newName, emptyMap(), emptyMap())
        val drawn = draft.cards.forDriver(draft.grid)
        val saved = own.with(draft.grid, drawn)
            .with(draft.grid.other, source?.get(draft.grid.other) ?: drawn.arrangedOn(draft.grid.other))
        val all = if (own in layouts) layouts.map { if (it.id == saved.id) saved else it } else layouts + saved
        return Edit(copy(layouts = all).assign(slot, saved.id).copy(selected = slot))
    }

    /** The copy is the last of [layouts]. */
    fun duplicate(id: String, newName: String): DeckConfig {
        val source = layout(id) ?: return this
        return copy(layouts = layouts + source.copy(id = newId("u", layouts.map { it.id }), name = newName))
    }

    /** Only the user's own; a blank name changes nothing. */
    fun rename(id: String, name: String) =
        if (name.isBlank()) this else copy(layouts = layouts.map { if (it.id == id) it.copy(name = name.trim()) else it })

    /** Only the user's own. An active one gives its place to a preset that is not active. */
    fun delete(id: String): DeckConfig {
        if (layouts.none { it.id == id }) return this
        return copy(
            layouts = layouts.filter { it.id != id },
            active = fillSlots(active.map { a -> a.takeIf { it != id } }, active.size, Preset.entries.map { it.id }),
        )
    }

    // App cards

    /**
     * Changes the card [id] in every layout that has it, or creates one (last of [appCards]) when [id] is null. To create and place
     * in one step, add it to the draft next and drop this result if there is no space.
     */
    fun saveAppCard(id: String?, name: String, apps: List<String>, video: Boolean): Edit<DeckConfig> {
        if (apps.isEmpty()) return Edit(this, Refusal.NO_APPS)
        val card = AppCard(id ?: newId("c", appCards.map { it.id }), name.trim().ifEmpty { null }, apps.distinct(), video)
        val known = appCards.any { it.id == card.id }
        return Edit(copy(appCards = if (known) appCards.map { if (it.id == card.id) card else it } else appCards + card))
    }

    /** The app picked in the card's strip. */
    fun chooseApp(id: String, packageName: String) =
        copy(appCards = appCards.map { if (it.id == id && packageName in it.apps) it.copy(chosen = packageName) else it })

    // Rail

    /** Puts [action] in one of the five places; if it is already in another, the two change places. */
    fun chooseQuick(slot: Int, action: QuickAction) = copy(quick = quick.withSwap(slot, action))
}

private fun newId(prefix: String, used: List<String>) = generateSequence(1) { it + 1 }.map { "$prefix$it" }.first { it !in used }

private fun <T> List<T>.withSwap(slot: Int, value: T) = mapIndexed { i, old ->
    when {
        i == slot -> value
        old == value -> this[slot]
        else -> old
    }
}

/** [slots] in place, with every null, repeated or missing one replaced by the next unused [spare]. */
internal fun <T : Any> fillSlots(slots: List<T?>, count: Int, spare: List<T>): List<T> {
    val kept = List(count) { i -> slots.getOrNull(i)?.takeIf { slots.indexOf(it) == i } }
    val unused = (spare - kept.filterNotNull().toSet()).iterator()
    return kept.map { it ?: unused.next() }
}
