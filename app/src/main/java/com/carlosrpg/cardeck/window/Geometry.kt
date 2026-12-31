package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.PxRect

/** Pixels taken by the car's bars, measured at run time. */
data class Bars(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0)

fun PxRect.overlaps(o: PxRect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom

/** Whether [o] is inside this rectangle, give or take a few pixels: windows may be rounded by the system. */
fun PxRect.holds(o: PxRect, slack: Int = SLACK) =
    o.left >= left - slack && o.top >= top - slack && o.right <= right + slack && o.bottom <= bottom + slack

fun PxRect.near(o: PxRect) = holds(o) && o.holds(this)

private const val SLACK = 4

private fun PxRect.beside(o: PxRect) = top < o.bottom && o.top < bottom
private fun PxRect.inLine(o: PxRect) = left < o.right && o.left < right

/** What both have; without a size when they do not touch. */
fun PxRect.cut(o: PxRect) = PxRect(maxOf(left, o.left), maxOf(top, o.top), minOf(right, o.right), minOf(bottom, o.bottom))

/**
 * Whether one of the windows [under] lies above one of [over], which is about to move to the bounds given there. [order]: all there are,
 * the lowest first, those of [under] in their new places already.
 */
fun hides(order: List<Pair<String, PxRect>>, under: Set<String>, over: Map<String, PxRect>) = order.withIndex().any { (i, one) ->
    val at = over[one.first] ?: return@any false
    order.drop(i + 1).any { (id, bounds) -> id in under && bounds.overlaps(at) }
}

/** One window for neighbouring [cards], each at its own pixels of the screen, and for the gaps between and around them. */
data class Area(val bounds: PxRect, val cards: Map<String, PxRect>)

/** The centre without its apps: [gaps] is what no area reaches. No two overlap, but where an app lies over a card. */
data class Tiles(val areas: List<Area>, val gaps: List<PxRect>)

/** Few windows for all [cards] in this rectangle, none over [blocked]: the apps, their headers and the panes in their place. */
fun PxRect.tiles(cards: Map<String, PxRect>, blocked: Collection<PxRect>): Tiles {
    val order = compareBy<Area>({ it.bounds.top }, { it.bounds.left })
    var areas = cards.map { (id, at) -> Area(at, mapOf(id to at)) }.sortedWith(order)
    while (true) areas = joined(areas, blocked)?.sortedWith(order) ?: break
    val grown = areas.toMutableList()
    grown.forEachIndexed { i, area ->
        var r = area.bounds
        // An app that is not in its cell lies over this card: no more of it may be covered than the card does.
        if (blocked.any(r::overlaps)) return@forEachIndexed
        val others = blocked + grown.filter { it !== area }.map { it.bounds }
        r = r.copy(
            left = others.filter { it.beside(r) && it.right <= r.left }.maxOfOrNull { it.right }?.coerceAtLeast(left) ?: left,
            right = others.filter { it.beside(r) && it.left >= r.right }.minOfOrNull { it.left }?.coerceAtMost(right) ?: right,
        )
        r = r.copy(
            top = others.filter { it.inLine(r) && it.bottom <= r.top }.maxOfOrNull { it.bottom }?.coerceAtLeast(top) ?: top,
            bottom = others.filter { it.inLine(r) && it.top >= r.bottom }.minOfOrNull { it.top }?.coerceAtMost(bottom) ?: bottom,
        )
        grown[i] = area.copy(bounds = r)
    }
    return Tiles(grown, without(blocked + grown.map { it.bounds }))
}

/** The first two that can be one window, with all that the rectangle around both touches; null: none can. */
private fun joined(all: List<Area>, blocked: Collection<PxRect>): List<Area>? {
    for ((i, a) in all.withIndex()) for (b in all.drop(i + 1)) {
        var parts = listOf(a, b)
        var box: PxRect
        while (true) {
            val each = parts.map { it.bounds }
            box = PxRect(each.minOf { it.left }, each.minOf { it.top }, each.maxOf { it.right }, each.maxOf { it.bottom })
            val touched = all.filter { it.bounds.overlaps(box) }
            if (touched.size == parts.size) break
            parts = touched
        }
        if (blocked.none(box::overlaps)) return all - parts.toSet() + Area(box, parts.flatMap { it.cards.toList() }.toMap())
    }
    return null
}

/**
 * Where everything goes, from the prototype's 900-unit wide drawing ([unit] is one of its pixels). [cover]: the strip and the dock lie
 * over the car's bars, and are at least as tall; otherwise all is inside the bars. Bars on the sides are never covered.
 * [showRail] false: the rail has no width, and the centre has it. [caption]: the height of the title bar that Android draws inside an
 * app's window, 0 when it draws none. The app's header covers it and ends where it ends, so that nothing of the app itself is hidden:
 * the part of the header that is higher is above the window.
 */
class DeckFrame(
    val screen: PxRect, bars: Bars, val cover: Boolean, side: DriverSide, showRail: Boolean = true, private val caption: Int = 0,
) {
    val unit = minOf(screen.width, screen.height) / 900f
    val grid = if (screen.height >= screen.width) Grid.PORTRAIT else Grid.LANDSCAPE
    val gap = u(12)

    /** What is ours to cover. */
    val usable = PxRect(
        screen.left + bars.left, screen.top + if (cover) 0 else bars.top,
        screen.right - bars.right, screen.bottom - if (cover) 0 else bars.bottom,
    )
    val strip = usable.copy(bottom = usable.top + maxOf(u(56), if (cover) bars.top else 0))
    val dock = usable.copy(top = usable.bottom - maxOf(u(122), if (cover) bars.bottom else 0))
    val rail: PxRect
    val centre: PxRect

    init {
        val width = if (showRail) u(RAIL) else 0
        val beside = if (showRail) 0 else u(14)
        val x = if (side == DriverSide.LEFT) usable.left else usable.right - width
        rail = PxRect(x, strip.bottom, x + width, dock.top)
        centre = if (side == DriverSide.LEFT) {
            PxRect(rail.right + beside, strip.bottom, usable.right - u(14), dock.top)
        } else {
            PxRect(usable.left + u(14), strip.bottom, rail.left - beside, dock.top)
        }
    }

    /**
     * One pixel of the margin beside the centre that nothing of ours ever covers: the accessibility service does not list a window
     * that touchable ones cover completely, and the deck must always see an app or a phone projection that comes to the front.
     */
    val eye = (if (side == DriverSide.LEFT) usable.right - 1 else usable.left).let { PxRect(it, dock.top - 1, it + 1, dock.top) }

    fun cell(rect: CellRect) = grid.toPx(rect, centre, gap)

    /** Enough for a finger: with an app over the whole centre the way back is in it. */
    val headerHeight = maxOf(u(56), caption)

    /** Where the window of the app in this cell goes. */
    fun window(rect: CellRect) = cell(rect).let { it.copy(top = it.top + headerHeight - caption) }

    /** Our header of an app's [window]. */
    fun header(window: PxRect) = (window.top + caption).let { window.copy(top = it - headerHeight, bottom = it) }

    /** What is left beside the centre and the bars, except [eye], for panes of their own with the wallpaper. [apps]: with their headers. */
    fun edges(apps: Collection<PxRect>): List<PxRect> = usable.without(listOf(strip, rail, dock, centre, eye) + apps)

    /**
     * Whether a pane over an app's window may stay while a sheet is open. No window is moved then, but the frame may have changed: what is
     * no longer inside the centre, and so under the sheet, would lie over the rail or a bar.
     */
    fun staysUnderSheet(over: PxRect) = centre.holds(over)

    private fun u(units: Int) = (units * unit).toInt()

    companion object {
        /** The rail's width, in units. */
        const val RAIL = 118
    }
}
