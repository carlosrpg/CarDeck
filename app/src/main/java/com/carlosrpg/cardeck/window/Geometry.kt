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

    val headerHeight = maxOf(u(48), caption)

    /** Where the window of the app in this cell goes. */
    fun window(rect: CellRect) = cell(rect).let { it.copy(top = it.top + headerHeight - caption) }

    /** Our header of an app's [window]. */
    fun header(window: PxRect) = (window.top + caption).let { window.copy(top = it - headerHeight, bottom = it) }

    /** What no pane, their headers included, and no app covers, except [eye]: the gaps, for panes of their own with the wallpaper. */
    fun fillers(apps: Collection<PxRect>, panes: Collection<PxRect>): List<PxRect> = usable.without(apps + panes + eye)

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
