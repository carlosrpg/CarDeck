package com.carlosrpg.cardeck.model

/** What can be drawn over the instrument cluster. The names are stored in the user's file. */
enum class ClusterWidget { SPEED, CLIMATE, BATTERY, FUEL, RANGE, MEDIA, WEATHER, TYRES, TRIP, CONSUMPTION, BATTERY_MODE, REGEN }

/**
 * The places of the cluster, one widget in each: down the left side, then down the right. The middle is left to the map's own turn, car
 * and trip summary.
 */
val CLUSTER_WIDGETS: List<ClusterWidget?> =
    listOf(null, null, ClusterWidget.SPEED, ClusterWidget.CLIMATE, ClusterWidget.BATTERY, ClusterWidget.MEDIA)

/** How many of the places are on the left. */
const val CLUSTER_SIDE = 3
