package com.carlosrpg.cardeck.model

/** Columns x rows. */
data class CellSize(val cols: Int, val rows: Int)

/** What a layout places: one of the built-in cards or an app card. A layout holds each card at most once. */
sealed interface CardId {
    /** The name in the stored file. */
    val key: String

    /** Supported sizes, the preferred (largest) first. A card also takes any space at least as large as one of them. */
    fun sizes(grid: Grid): List<CellSize>

    fun fits(rect: CellRect, grid: Grid) = sizes(grid).any { rect.cols >= it.cols && rect.rows >= it.rows }
}

/** The names are stored in the user's file: renaming one drops that card from saved layouts. */
enum class BuiltinCard(private val portrait: List<CellSize>, private val landscape: List<CellSize>) : CardId {
    MEDIA(sizes(6 to 2, 6 to 1, 4 to 1, 2 to 3), sizes(4 to 2, 6 to 1, 4 to 1, 2 to 2)),
    CLIMATE(sizes(3 to 4, 3 to 3, 2 to 3), sizes(3 to 2, 2 to 2)),
    CAR_MODE(sizes(3 to 4, 3 to 3, 2 to 3), sizes(4 to 2, 3 to 2)),
    AUTONOMY(sizes(3 to 3, 2 to 3), sizes(3 to 2, 2 to 2)),
    NAVIGATION(sizes(6 to 2, 3 to 2, 2 to 3), sizes(4 to 2, 3 to 2, 2 to 2)),
    ASSIST(sizes(3 to 3), sizes(3 to 2)),
    WEATHER(sizes(6 to 2, 3 to 3, 2 to 3), sizes(4 to 2, 3 to 2, 2 to 2)),
    TRIPS(sizes(3 to 3), sizes(3 to 2)),
    NOTIFICATIONS(sizes(6 to 4, 3 to 4, 3 to 3), sizes(4 to 4, 4 to 3, 3 to 2)),
    MESSAGES(sizes(6 to 4, 3 to 4, 3 to 3), sizes(4 to 4, 4 to 3, 3 to 2)),
    TYRES(sizes(3 to 3, 2 to 3), sizes(3 to 2, 2 to 2)),
    CONSUMPTION(sizes(6 to 2, 3 to 3), sizes(4 to 2, 3 to 2)),
    CLOCK(sizes(3 to 3, 2 to 3), sizes(4 to 2, 3 to 2, 2 to 2)),
    FAVOURITES(sizes(6 to 2), sizes(4 to 2, 3 to 2));

    override val key get() = name.lowercase()
    override fun sizes(grid: Grid) = if (grid == Grid.PORTRAIT) portrait else landscape
}

/** A place for the [AppCard] with this id. */
data class AppCardId(val id: String) : CardId {
    override val key get() = "$APP_PREFIX$id"
    override fun sizes(grid: Grid) = if (grid == Grid.PORTRAIT) PORTRAIT else LANDSCAPE

    companion object {
        val NAV = AppCardId("nav")
        val VIDEO = AppCardId("video")
        private val PORTRAIT = sizes(6 to 6, 6 to 4, 4 to 4, 3 to 4, 3 to 3, 2 to 3)
        private val LANDSCAPE = sizes(6 to 6, 6 to 4, 4 to 4, 4 to 3, 3 to 3, 3 to 2, 2 to 2)
    }
}

/**
 * One definition, shared by every layout that places it.
 * [name] is what the user typed; null: the UI names it (by [id] for the two defaults).
 * [apps] are package names in the user's order, never empty. [chosen] is the app picked in the strip; null: the first.
 */
data class AppCard(
    val id: String,
    val name: String?,
    val apps: List<String>,
    val chosen: String? = null,
) {
    /**
     * The app to draw, skipping what cannot be drawn: not installed, or already drawn by a card before this one in reading order.
     * Null: none is left.
     */
    fun appToShow(isAvailable: (String) -> Boolean): String? =
        chosen?.takeIf { it in apps && isAvailable(it) } ?: apps.firstOrNull(isAvailable)

    companion object {
        /** Used by the presets, so a configuration always has them. */
        val DEFAULTS = listOf(
            AppCard(AppCardId.NAV.id, null, listOf("com.carlosrpg.waze", "com.waze", "com.google.android.apps.maps")),
            AppCard(AppCardId.VIDEO.id, null, listOf(YOUTUBE, YOUTUBE_CAR, "com.netflix.mediaclient")),
        )
    }
}

internal const val APP_PREFIX = "app:"
internal const val YOUTUBE = "com.google.android.youtube"

/** The edition for cars with Google built in, and the one of the emulator. */
internal const val YOUTUBE_CAR = "com.google.android.apps.automotive.youtube"

private fun sizes(vararg s: Pair<Int, Int>) = s.map { CellSize(it.first, it.second) }
