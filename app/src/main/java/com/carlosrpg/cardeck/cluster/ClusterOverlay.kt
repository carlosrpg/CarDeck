package com.carlosrpg.cardeck.cluster

import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.totalRange
import com.carlosrpg.cardeck.media.MediaState
import com.carlosrpg.cardeck.model.ClusterLayout
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.trip.TripsState
import com.carlosrpg.cardeck.weather.WeatherState
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the widgets show. [config] is null until the user's file is read. */
class ClusterFeeds(
    val config: StateFlow<DeckConfig?>, val car: CarRepository, val media: StateFlow<MediaState>, val weather: StateFlow<WeatherState>,
    val trips: StateFlow<TripsState>,
) {
    /** The widgets under the user's finger, which the cluster follows before they are saved. */
    val draft = MutableStateFlow<ClusterLayout?>(null)
}

/** The widgets' window on the cluster's display: over whatever map is there, and never touched. Main thread only. */
class ClusterOverlay(private val context: Context, private val feeds: ClusterFeeds, private val state: StateFlow<ClusterState>) {
    private class Shown(val display: Int, val view: ComposeView, val windows: WindowManager, val owner: Owner)

    /** What the widgets read is read only while they are there. */
    private class Owner : SavedStateRegistryOwner {
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle = LifecycleRegistry(this)
        override val savedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
    }

    private var shown: Shown? = null

    /** Throws when the system refuses the window. */
    fun show(display: Display) {
        if (shown?.run { this.display == display.displayId && view.isAttachedToWindow } == true) return
        hide()
        val there = context.createDisplayContext(display)
        val windows = there.getSystemService(WindowManager::class.java)
        val owner = Owner()
        val view = ComposeView(there).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { Widgets(feeds, state) }
        }
        try {
            windows.addView(view, params())
        } catch (e: RuntimeException) {
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
            throw e
        }
        shown = Shown(display.displayId, view, windows, owner)
    }

    fun hide() {
        val old = shown ?: return
        shown = null
        // Its display may be gone, and the window with it.
        runCatching { old.windows.removeViewImmediate(old.view) }.onFailure { Log.w("DeckCluster", "remove", it) }
        old.owner.lifecycle.currentState = Lifecycle.State.DESTROYED
    }

    private fun params() = LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        // The places are of the whole display.
        setFitInsetsTypes(0)
        title = WIDGETS_TITLE
    }
}

/** The car's, in pixels. */
internal const val CLUSTER_WIDTH = 1920
internal const val CLUSTER_HEIGHT = 720

/** The cluster's width and height in the units that the widgets are drawn in. */
internal const val WIDE = 960f
internal const val HIGH = 360f

@Composable
private fun Widgets(feeds: ClusterFeeds, state: StateFlow<ClusterState>) {
    val config = feeds.config.collectAsStateWithLifecycle().value ?: return
    val draft by feeds.draft.collectAsStateWithLifecycle()
    val cluster by state.collectAsStateWithLifecycle()
    val data = clusterData(feeds.car, feeds.media, feeds.weather, feeds.trips)
    DeckTheme(config.skin, dark = true) {
        // Without a map, black: a window that Google Maps has opened there by itself may be behind.
        val ground = if (cluster.shown == ClusterView.WIDGETS) Color.Black else Color.Transparent
        ClusterWidgets(draft ?: config.clusterLayout, data, Modifier.fillMaxSize().background(ground))
    }
}

/** The widgets as they are on the cluster, for the cluster itself and for its picture. [onPlaced]: where each is, in pixels of this. */
@Composable
internal fun ClusterWidgets(
    layout: ClusterLayout, data: ClusterData, modifier: Modifier = Modifier, onPlaced: (ClusterWidget, Rect) -> Unit = { _, _ -> },
) = BoxWithConstraints(modifier) {
    val width = constraints.maxWidth
    layout.placed.forEach { at ->
        key(at.widget) {
            Box(
                Modifier.layout { measurable, room ->
                    val it = measurable.measure(room.copy(minWidth = 0, minHeight = 0))
                    layout(room.maxWidth, room.maxHeight) {
                        // Whole on the cluster, whatever its size grows to.
                        val x = (at.x * room.maxWidth - it.width / 2f).roundToInt().coerceIn(0, room.maxWidth - it.width)
                        val y = (at.y * room.maxHeight - it.height / 2f).roundToInt().coerceIn(0, room.maxHeight - it.height)
                        it.place(x, y)
                        onPlaced(at.widget, Rect(Offset(x.toFloat(), y.toFloat()), Size(it.width.toFloat(), it.height.toFloat())))
                    }
                },
            ) {
                WidgetIn(width * layout.scale * at.scale, at.widget, data)
            }
        }
    }
}

/** As on a cluster [width] pixels wide. */
@Composable
internal fun WidgetIn(width: Float, widget: ClusterWidget, data: ClusterData) =
    CompositionLocalProvider(LocalDensity provides Density(width / WIDE, 1f)) { ClusterWidgetView(widget, data) }

/** All that the widgets and the picture of the car's own panel show of the car. */
internal val CLUSTER_GROUPS = arrayOf(
    CarGroup.DRIVE, CarGroup.CLIMATE, CarGroup.OUTSIDE, CarGroup.ENERGY, CarGroup.TYRES, CarGroup.LAST_50, CarGroup.MODES, CarGroup.ASSIST,
)

@Composable
internal fun clusterData(car: CarRepository, media: StateFlow<MediaState>, weather: StateFlow<WeatherState>, trips: StateFlow<TripsState>) =
    ClusterData(
        car.shown(*CLUSTER_GROUPS), trips.collectAsStateWithLifecycle().value.current,
        weather.collectAsStateWithLifecycle().value.forecast, media.collectAsStateWithLifecycle().value.track,
    )

internal val CarState.wholeRangeKm get() = totalRange(electricRangeKm, fuelRangeKm, batterySoc, fuelPercent)
