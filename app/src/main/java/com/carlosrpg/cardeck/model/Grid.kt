package com.carlosrpg.cardeck.model

/** The cells of the centre area, one grid per screen orientation. */
enum class Grid(val cols: Int, val rows: Int) {
    PORTRAIT(6, 12),
    LANDSCAPE(12, 6);

    val other get() = if (this == PORTRAIT) LANDSCAPE else PORTRAIT

    /** A card over the whole centre area: a zoomed card, an app opened in the centre. */
    val whole get() = CellRect(1, 1, cols, rows)

    /**
     * The pixels of [rect] in [area], with [gap] pixels between neighbours and none at the edges. Boundaries come from one
     * shared division, so neighbours are always exactly [gap] apart and the last cell ends on the last pixel of the area.
     */
    fun toPx(rect: CellRect, area: PxRect, gap: Int): PxRect {
        fun x(col: Int) = area.left + (area.width + gap) * (col - 1) / cols
        fun y(row: Int) = area.top + (area.height + gap) * (row - 1) / rows
        return PxRect(x(rect.col), y(rect.row), x(rect.col + rect.cols) - gap, y(rect.row + rect.rows) - gap)
    }
}

/** Whole cells. The first column and row are 1, as in the prototype. */
data class CellRect(val col: Int, val row: Int, val cols: Int, val rows: Int) {
    fun overlaps(o: CellRect) =
        col < o.col + o.cols && o.col < col + cols && row < o.row + o.rows && o.row < row + rows

    /** Written so that a huge number in a damaged file cannot overflow. */
    fun isInside(grid: Grid) =
        col in 1..grid.cols && row in 1..grid.rows && cols in 1..grid.cols + 1 - col && rows in 1..grid.rows + 1 - row

    fun mirrored(grid: Grid) = copy(col = grid.cols + 2 - col - cols)
}

/** Pixels; [right] and [bottom] are just outside, as in android.graphics.Rect. */
data class PxRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    /**
     * What is left of this area without [holes], as few rectangles that do not overlap. Give it the app windows to know every pixel
     * a touchable pane must cover, or every card to know only the gaps and empty cells.
     */
    fun without(holes: List<PxRect>): List<PxRect> {
        val done = mutableListOf<PxRect>()
        val edges = (holes.flatMap { listOf(it.top, it.bottom) } + top + bottom).filter { it in top..bottom }.distinct().sorted()
        edges.zipWithNext { y0, y1 ->
            fun add(x0: Int, x1: Int) {
                if (x0 >= x1) return
                val above = done.indexOfFirst { it.left == x0 && it.right == x1 && it.bottom == y0 }
                if (above >= 0) done[above] = done[above].copy(bottom = y1) else done += PxRect(x0, y0, x1, y1)
            }
            var x = left
            holes.filter { it.top < y1 && it.bottom > y0 }.sortedBy { it.left }.forEach {
                add(x, minOf(it.left, right))
                x = maxOf(x, it.right)
            }
            add(x, right)
        }
        return done
    }
}
