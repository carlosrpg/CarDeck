package com.carlosrpg.cardeck.model

import kotlin.math.abs
import kotlin.math.roundToInt

/** What can be drawn over the instrument cluster. The names are stored in the user's file. */
enum class ClusterWidget { SPEED, CLIMATE, BATTERY, FUEL, RANGE, MEDIA, WEATHER, TYRES, TRIP, CONSUMPTION, BATTERY_MODE, REGEN }

/** [x] and [y]: the widget's centre, as a part of the cluster's width and height. [scale]: its own size, on top of the layout's. */
data class PlacedWidget(val widget: ClusterWidget, val x: Float, val y: Float, val scale: Float = 1f)

/** The widgets of the cluster, the last one on top. [scale]: the size of all of them. */
data class ClusterLayout(val placed: List<PlacedWidget> = DEFAULT, val scale: Float = 1f) {
    operator fun get(widget: ClusterWidget?) = placed.find { it.widget == widget }

    /** With [widget] at ([x], [y]), on the grid and on top of the others. */
    fun with(widget: ClusterWidget, x: Float, y: Float) =
        copy(placed = without(widget).placed + PlacedWidget(widget, snap(x, GRID_X), snap(y, GRID_Y), get(widget)?.scale ?: 1f))

    fun without(widget: ClusterWidget) = copy(placed = placed.filter { it.widget != widget })

    /** [widget] at [scale], or all of them for null. */
    fun resized(widget: ClusterWidget?, scale: Float) = scale.coerceIn(SCALES).let { size ->
        if (widget == null) copy(scale = size) else copy(placed = placed.map { if (it.widget == widget) it.copy(scale = size) else it })
    }

    /** From a corner, which moves the centre too. Off the grid, or the corner across from it would not stay where it is. */
    fun resized(widget: ClusterWidget, scale: Float, x: Float, y: Float) = resized(widget, scale).run {
        copy(placed = placed.map { if (it.widget == widget) it.copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f)) else it })
    }

    /** With [widget] in the first spot where it covers no other. */
    fun withAdded(widget: ClusterWidget): ClusterLayout {
        val (x, y) = SPOTS.find { (x, y) ->
            placed.none {
                abs(it.x - x) < (it.widget.width * it.scale + widget.width) * scale / 2 &&
                    abs(it.y - y) < (it.scale + 1) * HEIGHT * scale / 2
            }
        } ?: SPOTS.first()
        return with(widget, x, y)
    }

    companion object {
        /** How much smaller or larger than usual one widget, or all of them, can be. */
        val SCALES = .5f..2f

        /** 20 units of the cluster's 1920 x 720: neighbours line up without effort. */
        private const val GRID_X = 96
        private const val GRID_Y = 36

        private const val HEIGHT = .1f
        /** About as wide as it gets. */
        private val ClusterWidget.width
            get() = when (this) {
                ClusterWidget.MEDIA, ClusterWidget.CONSUMPTION, ClusterWidget.BATTERY_MODE, ClusterWidget.REGEN -> .18f
                else -> .125f
            }

        /**
         * The six places that the widgets had before they could be moved: down the left side, then down the right. Only an oval in the
         * middle of the cluster is seen, about 1536 wide, and in it the maps have their turn card at the upper left, the car at the
         * bottom centre with the speed beside it, and the trip below. The oval is approximate, and how high the turn card gets is not
         * yet seen on the car.
         */
        internal val PLACES = listOf(.36f to .23f, .285f to .61f, .285f to .73f, .635f to .23f, .71f to .61f, .745f to .73f)

        /** Then whatever else is free in the oval. */
        private val SPOTS = PLACES + (4..16).flatMap { y -> listOf(.65f, .35f, .5f, .25f, .75f).map { it to y / 20f } }

        internal fun at(place: Int, widget: ClusterWidget) = PLACES[place].let { (x, y) -> PlacedWidget(widget, x, y) }

        private val DEFAULT =
            listOf(at(2, ClusterWidget.SPEED), at(3, ClusterWidget.CLIMATE), at(4, ClusterWidget.BATTERY), at(5, ClusterWidget.MEDIA))

        private fun snap(v: Float, steps: Int) = (v.coerceIn(0f, 1f) * steps).roundToInt() / steps.toFloat()
    }
}
