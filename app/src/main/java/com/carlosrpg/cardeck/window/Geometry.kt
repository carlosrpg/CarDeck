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

/**
 * Where everything goes, from the prototype's 900-unit wide drawing ([unit] is one of its pixels). [cover]: the strip and the dock lie
 * over the car's bars, and are at least as tall; otherwise all is inside the bars. Bars on the sides are never covered.
 */
class DeckFrame(val screen: PxRect, bars: Bars, val cover: Boolean, side: DriverSide) {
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
        val x = if (side == DriverSide.LEFT) usable.left else usable.right - u(118)
        rail = PxRect(x, strip.bottom, x + u(118), dock.top)
        centre = if (side == DriverSide.LEFT) {
            PxRect(rail.right, strip.bottom, usable.right - u(14), dock.top)
        } else {
            PxRect(usable.left + u(14), strip.bottom, rail.left, dock.top)
        }
    }

    fun cell(rect: CellRect) = grid.toPx(rect, centre, gap)

    /**
     * What no pane and no app covers: the gaps, for untitled touchable panes. With no app on screen one pixel stays open, because the
     * accessibility service does not list a window that touchable ones cover completely, and the deck must see an app coming to the front.
     */
    fun fillers(apps: Collection<PxRect>, panes: Collection<PxRect>): List<PxRect> {
        val eye = PxRect(centre.right - 1, centre.bottom - 1, centre.right, centre.bottom)
        return usable.without(apps + panes + if (apps.isEmpty()) listOf(eye) else emptyList())
    }

    private fun u(units: Int) = (units * unit).toInt()
}
