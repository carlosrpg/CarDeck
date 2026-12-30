package com.carlosrpg.cardeck.model

import com.carlosrpg.cardeck.model.BuiltinCard.ASSIST
import com.carlosrpg.cardeck.model.BuiltinCard.AUTONOMY
import com.carlosrpg.cardeck.model.BuiltinCard.CLIMATE
import com.carlosrpg.cardeck.model.BuiltinCard.CLOCK
import com.carlosrpg.cardeck.model.BuiltinCard.FAVOURITES
import com.carlosrpg.cardeck.model.BuiltinCard.MEDIA
import com.carlosrpg.cardeck.model.BuiltinCard.TRIPS
import com.carlosrpg.cardeck.model.AppCardId.Companion.NAV
import com.carlosrpg.cardeck.model.AppCardId.Companion.VIDEO

typealias Cards = Map<CardId, CellRect>

/**
 * Always stored as for a driver on the left; [DeckConfig.cards] gives the cards as shown.
 * The two arrangements are independent: a card may be in one and not in the other. [name] is null for presets (the UI names them).
 */
data class Layout(val id: String, val name: String?, val portrait: Cards, val landscape: Cards) {
    operator fun get(grid: Grid) = if (grid == Grid.PORTRAIT) portrait else landscape
    fun with(grid: Grid, cards: Cards) = if (grid == Grid.PORTRAIT) copy(portrait = cards) else copy(landscape = cards)
    val isValid get() = Grid.entries.all { this[it].isValid(it) }
}

/** The driver sits on the left: cards with buttons take the left columns, map and video the right. */
enum class Preset(portrait: Cards, landscape: Cards) {
    DUO(
        mapOf(NAV to c(1, 1, 6, 6), VIDEO to c(1, 7, 6, 5), MEDIA to c(1, 12, 6, 1)),
        mapOf(VIDEO to c(1, 1, 7, 5), MEDIA to c(1, 6, 7, 1), NAV to c(8, 1, 5, 6)),
    ),
    MINI(
        mapOf(NAV to c(1, 1, 6, 8), MEDIA to c(1, 9, 2, 4), VIDEO to c(3, 9, 4, 4)),
        mapOf(
            VIDEO to c(1, 1, 4, 3), MEDIA to c(1, 4, 4, 1), CLIMATE to c(1, 5, 2, 2), AUTONOMY to c(3, 5, 2, 2), NAV to c(5, 1, 8, 6),
        ),
    ),
    NAVEGAR(
        mapOf(
            NAV to c(1, 1, 6, 7), MEDIA to c(1, 8, 6, 2), CLIMATE to c(1, 10, 2, 3), AUTONOMY to c(3, 10, 2, 3), CLOCK to c(5, 10, 2, 3),
        ),
        mapOf(
            MEDIA to c(1, 1, 4, 2), CLIMATE to c(1, 3, 2, 2), AUTONOMY to c(3, 3, 2, 2), CLOCK to c(1, 5, 4, 2), NAV to c(5, 1, 8, 6),
        ),
    ),
    COLUNA(
        mapOf(
            MEDIA to c(1, 1, 2, 3), CLIMATE to c(1, 4, 2, 3), AUTONOMY to c(1, 7, 2, 3), CLOCK to c(1, 10, 2, 3), NAV to c(3, 1, 4, 12),
        ),
        mapOf(MEDIA to c(1, 1, 2, 2), CLIMATE to c(1, 3, 2, 2), AUTONOMY to c(1, 5, 2, 2), NAV to c(3, 1, 10, 6)),
    ),
    PAINEL(
        mapOf(
            CLIMATE to c(1, 1, 3, 4), NAV to c(4, 1, 3, 4), MEDIA to c(1, 5, 6, 2), ASSIST to c(1, 7, 3, 3),
            AUTONOMY to c(4, 7, 3, 3), TRIPS to c(1, 10, 3, 3), CLOCK to c(4, 10, 3, 3),
        ),
        mapOf(
            MEDIA to c(1, 1, 6, 2), CLIMATE to c(1, 3, 2, 2), ASSIST to c(3, 3, 4, 2), FAVOURITES to c(1, 5, 3, 2),
            TRIPS to c(4, 5, 3, 2), NAV to c(7, 1, 6, 4), CLOCK to c(7, 5, 3, 2), AUTONOMY to c(10, 5, 3, 2),
        ),
    ),
    CINEMA(
        mapOf(
            VIDEO to c(1, 1, 6, 6), MEDIA to c(1, 7, 6, 1), CLIMATE to c(1, 8, 3, 3), AUTONOMY to c(4, 8, 3, 3),
            FAVOURITES to c(1, 11, 6, 2),
        ),
        mapOf(
            CLIMATE to c(1, 1, 4, 2), FAVOURITES to c(1, 3, 4, 2), AUTONOMY to c(1, 5, 4, 2), VIDEO to c(5, 1, 8, 5),
            MEDIA to c(5, 6, 8, 1),
        ),
    );

    val layout = Layout(name.lowercase(), null, portrait, landscape)
    val id get() = layout.id

    companion object {
        fun of(id: String) = entries.find { it.id == id }
    }
}

/** At least one card, every card inside the grid, large enough, and none over another. */
fun Cards.isValid(grid: Grid) = isNotEmpty() &&
    all { (id, r) -> r.isInside(grid) && id.fits(r, grid) } &&
    values.toList().let { all -> all.indices.none { i -> all.drop(i + 1).any(all[i]::overlaps) } }

fun Cards.mirrored(grid: Grid): Cards = mapValues { it.value.mirrored(grid) }

/** The first free place, trying the sizes in order and scanning row by row. */
internal fun Cards.freeSpot(sizes: List<CellSize>, grid: Grid): CellRect? = sizes.firstNotNullOfOrNull { s ->
    (1..grid.rows + 1 - s.rows).firstNotNullOfOrNull { row ->
        (1..grid.cols + 1 - s.cols).map { CellRect(it, row, s.cols, s.rows) }.find { r -> values.none(r::overlaps) }
    }
}

/**
 * The same cards placed on [grid] from nothing, for a layout the user has drawn in one orientation only: as large as lets the most
 * cards in, the ones with buttons first so that they land on the driver's side.
 */
internal fun Cards.arrangedOn(grid: Grid): Cards {
    val order = keys.sortedBy { it is AppCardId }
    return (0 until order.maxOf { it.sizes(grid).size }).map { skip ->
        order.fold(emptyMap<CardId, CellRect>()) { placed, id ->
            val sizes = id.sizes(grid)
            placed.freeSpot(sizes.drop(minOf(skip, sizes.size - 1)), grid)?.let { placed + (id to it) } ?: placed
        }
    }.maxBy { it.size }
}

private fun c(col: Int, row: Int, cols: Int, rows: Int) = CellRect(col, row, cols, rows)
