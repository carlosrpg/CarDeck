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
    /** Package names in the user's order. Empty: not chosen yet, the card shows the first installed apps. */
    val favourites: List<String> = emptyList(),
    /** Package names that get the warning in motion, in a card or in the centre area. */
    val videoApps: Set<String> = setOf(YOUTUBE, YOUTUBE_CAR, "com.netflix.mediaclient"),
    val active: List<String> = listOf(Preset.DUO.id, Preset.NAVEGAR.id, Preset.PAINEL.id),
    /** Index in [active]. */
    val selected: Int = 0,
    val quick: List<QuickAction> = QuickAction.DEFAULTS,
    /** False: the cards take the rail's width, and a button in the dock opens it for a moment. */
    val showRail: Boolean = true,
    val skin: Skin = Skin.AURORA,
    val mode: ThemeMode = ThemeMode.DARK,
    val driverSide: DriverSide = DriverSide.LEFT,
    val videoWarning: Boolean = true,
    val answerHome: Boolean = true,
    val startWithCar: Boolean = true,
    /** False: nothing of the deck runs by itself, whatever the other settings say, until the user switches it on again. */
    val enabled: Boolean = true,
    /** The strip and the dock lie over the car's own bars; false: everything fits between them. */
    val coverBars: Boolean = true,
    /** A new version is downloaded by itself, and offered on the deck. */
    val autoUpdate: Boolean = true,
    val cluster: ClusterView = ClusterView.CAR,
    val clusterWidgets: Boolean = true,
    /** What is in each place of the cluster, as in [CLUSTER_WIDGETS]; null: nothing. */
    val clusterPlaces: List<ClusterWidget?> = CLUSTER_WIDGETS,
    /** What people wrote is shown also while the car moves. */
    val messagesInMotion: Boolean = false,
    /** The first run has been gone through, or skipped. */
    val welcomed: Boolean = false,
    /** What the driver pays, for the cost of a trip. Null: not said. */
    val litrePrice: Double? = null,
    val kwhPrice: Double? = null,
) {
    val allLayouts get() = Preset.entries.map { it.layout } + layouts
    val currentLayout get() = layout(active[selected]) ?: Preset.DUO.layout

    fun layout(id: String) = allLayouts.find { it.id == id }
    fun appCard(id: AppCardId) = appCards.find { it.id == id.id }

    fun isVideoApp(packageName: String) = packageName in videoApps
    fun setVideo(packageName: String, on: Boolean) =
        copy(videoApps = if (on) videoApps + packageName else videoApps - packageName)

    /** The cards as shown, with the driver's side applied. */
    fun cards(layout: Layout, grid: Grid): Cards = layout[grid].forDriver(grid)

    // Its own inverse, so it also takes what the user drew back to the stored form.
    private fun Cards.forDriver(grid: Grid) = if (driverSide == DriverSide.RIGHT) mirrored(grid) else this

    // Active layouts

    /** The place of the next layout, for [by] 1, or of the previous one, for -1; goes around. */
    fun slotAfter(by: Int) = (selected + by).mod(active.size)

    /** Puts a layout in one of the three places; if it is already in another, the two change places. */
    fun assign(slot: Int, id: String) = if (layout(id) == null) this else copy(active = active.withSwap(slot, id))

    // Saved layouts

    fun edit(id: String, grid: Grid): LayoutDraft? = layout(id)?.let { LayoutDraft(id, grid, cards(it, grid)) }
    fun newLayout(grid: Grid) = LayoutDraft(null, grid, emptyMap())

    /** The other orientation of a layout that is drawn in one only, as [save] would make it. */
    fun arranged(draft: LayoutDraft): Edit<LayoutDraft> {
        val grid = draft.grid.other
        if (draft.cards.isEmpty()) return Edit(LayoutDraft(draft.sourceId, grid, emptyMap()))
        val cards = draft.cards.forDriver(draft.grid).arrangedOn(grid)
        return Edit(LayoutDraft(draft.sourceId, grid, cards.forDriver(grid)), leftOut = draft.cards.keys - cards.keys)
    }

    /**
     * Keeps [draft], puts it in place [slot] and shows it. An edited preset or a new layout becomes a new layout called [newName]
     * (its id when blank). The other orientation of a new layout is arranged from the one just drawn; the cards that found no space
     * there are in [Edit.leftOut].
     */
    fun save(draft: LayoutDraft, slot: Int, newName: String): Edit<DeckConfig> {
        if (draft.cards.isEmpty()) return Edit(this, Refusal.EMPTY_LAYOUT)
        val source = draft.sourceId?.let(::layout)
        val own = source?.takeIf { it in layouts } ?: newLayout(newName, emptyMap(), emptyMap())
        val drawn = draft.cards.forDriver(draft.grid)
        val other = source?.get(draft.grid.other) ?: drawn.arrangedOn(draft.grid.other)
        val saved = own.with(draft.grid, drawn).with(draft.grid.other, other)
        val all = if (own in layouts) layouts.map { if (it.id == saved.id) saved else it } else layouts + saved
        val leftOut = if (source == null) drawn.keys - other.keys else emptySet()
        return Edit(copy(layouts = all).assign(slot, saved.id).copy(selected = slot), leftOut = leftOut)
    }

    /** The copy is the last of [layouts], called [newName] (its id when blank). */
    fun duplicate(id: String, newName: String): DeckConfig {
        val source = layout(id) ?: return this
        return copy(layouts = layouts + newLayout(newName, source.portrait, source.landscape))
    }

    // A layout read back from the file always has a name, so it must have one here too.
    private fun newLayout(name: String, portrait: Cards, landscape: Cards): Layout {
        val id = newId("u", layouts.map { it.id })
        return Layout(id, name.trim().ifEmpty { id }, portrait, landscape)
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

    /** The three places and the two app cards of the presets as they were at first. What the user has made stays, saved. */
    fun restorePresets() = DeckConfig().let { first ->
        copy(active = first.active, selected = first.selected, appCards = first.appCards + appCards.filter { it.id !in DEFAULT_CARDS })
    }

    // App cards

    /** Whether it can be deleted: the presets' own cannot, nor one that a layout has. */
    fun isSpare(id: AppCardId) = id.id !in DEFAULT_CARDS && allLayouts.none { id in it.portrait || id in it.landscape }

    fun deleteAppCard(id: AppCardId) = if (isSpare(id)) copy(appCards = appCards.filter { it.id != id.id }) else this

    /**
     * Changes the card [id] in every layout that has it, or creates one (last of [appCards]) when [id] is null. To create and place
     * in one step, add it to the draft next and drop this result if there is no space.
     */
    fun saveAppCard(id: String?, name: String, apps: List<String>): Edit<DeckConfig> {
        if (apps.isEmpty()) return Edit(this, Refusal.NO_APPS)
        val old = appCards.find { it.id == id }
        val card = AppCard(
            id ?: newId("c", appCards.map { it.id }), name.trim().ifEmpty { null }, apps.distinct(), old?.chosen.takeIf { it in apps },
        )
        val known = old != null
        return Edit(copy(appCards = if (known) appCards.map { if (it.id == card.id) card else it } else appCards + card))
    }

    /** The app picked in the card's strip. */
    fun chooseApp(id: String, packageName: String) =
        copy(appCards = appCards.map { if (it.id == id && packageName in it.apps) it.copy(chosen = packageName) else it })

    // Rail

    /** Puts [action] in one of the five places; if it is already in another, the two change places. */
    fun chooseQuick(slot: Int, action: QuickAction) = copy(quick = quick.withSwap(slot, action))

    // Cluster

    /** Puts [widget] in one of the places, or empties it; if it is already in another, the two change places. */
    fun placeWidget(place: Int, widget: ClusterWidget?) = copy(
        clusterPlaces = if (widget == null) clusterPlaces.mapIndexed { i, old -> old.takeIf { i != place } }
        else clusterPlaces.withSwap(place, widget),
    )
}

private val DEFAULT_CARDS = AppCard.DEFAULTS.map { it.id }

/** [name], with a number when it is [used] already. */
fun freeName(name: String, used: Collection<String?>) =
    (listOf(name).asSequence() + generateSequence(2) { it + 1 }.map { "$name $it" }).first { it !in used }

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
