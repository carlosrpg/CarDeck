package com.carlosrpg.cardeck.cluster

import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.car.label
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.oneDecimal
import com.carlosrpg.cardeck.cards.orNone
import com.carlosrpg.cardeck.cards.psi
import com.carlosrpg.cardeck.cards.totalRange
import com.carlosrpg.cardeck.media.MediaState
import com.carlosrpg.cardeck.model.CLUSTER_SIDE
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.NONE
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.weather.WeatherState
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

/** What the widgets show. [config] is null until the user's file is read. */
class ClusterFeeds(
    val config: StateFlow<DeckConfig?>, val car: CarRepository, val media: StateFlow<MediaState>, val weather: StateFlow<WeatherState>,
)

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

internal const val CLUSTER_WIDTH = 1920
internal const val CLUSTER_HEIGHT = 720

/**
 * Where the widgets go, in the order of the user's places, on the cluster's 1920 x 720. Only an oval in the middle of it is seen, about
 * 1536 wide, and in it the maps have their turn card at the upper left, the car at the bottom centre with the speed beside it, and the trip
 * below. An alert may come up at the right, for a moment, between the first place there and the second. The oval is approximate, and how
 * high the turn card gets is not yet seen on the car.
 */
internal val CLUSTER_SPOTS = listOf(
    PxRect(375, 128, 805, 200), PxRect(240, 400, 670, 472), PxRect(330, 490, 670, 562),
    PxRect(1117, 128, 1545, 200), PxRect(1270, 400, 1680, 472), PxRect(1270, 490, 1590, 562),
)

@Composable
private fun Widgets(feeds: ClusterFeeds, state: StateFlow<ClusterState>) {
    val config = feeds.config.collectAsStateWithLifecycle().value ?: return
    val cluster by state.collectAsStateWithLifecycle()
    val car = feeds.car.shown(*CLUSTER_GROUPS)
    DeckTheme(config.skin, dark = true) {
        // Without a map, black: a window that Google Maps has opened there by itself may be behind.
        val ground = if (cluster.shown == ClusterView.WIDGETS) Color.Black else Color.Transparent
        BoxWithConstraints(Modifier.fillMaxSize().background(ground)) {
            CompositionLocalProvider(LocalDensity provides Density(constraints.maxWidth / CLUSTER_WIDTH.toFloat(), 1f)) {
                config.clusterPlaces.zip(CLUSTER_SPOTS).forEachIndexed { i, (widget, at) ->
                    // Towards the middle, away from the edge of the oval.
                    val side = if (i < CLUSTER_SIDE) Alignment.CenterEnd else Alignment.CenterStart
                    if (widget == null) return@forEachIndexed
                    Box(Modifier.absoluteOffset(at.left.dp, at.top.dp).size(at.width.dp, at.height.dp), side) {
                        Row(
                            Modifier.fillMaxHeight().background(Color(0xB0101820), RoundedCornerShape(18.dp)).padding(horizontal = 18.dp),
                            spacedBy(12.dp), Alignment.CenterVertically,
                        ) {
                            Glyph(widget.glyph, size = 40, color = Color(0xFFA9B4BC))
                            val text = widget.text(car, feeds.media, feeds.weather)
                            Words(text, size = 38, bold = true, color = Color(0xFFEEF3F5), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** All that the widgets show of the car. */
internal val CLUSTER_GROUPS =
    arrayOf(CarGroup.DRIVE, CarGroup.CLIMATE, CarGroup.ENERGY, CarGroup.TYRES, CarGroup.TRIP, CarGroup.LAST_50, CarGroup.MODES)

internal val CarState.wholeRangeKm get() = totalRange(electricRangeKm, fuelRangeKm, batterySoc, fuelPercent)

@Composable
internal fun ClusterWidget.text(car: CarState, media: StateFlow<MediaState>, weather: StateFlow<WeatherState>): String {
    val locale = Locale.getDefault()
    fun Int?.with(unit: String) = this?.let { "$it$unit" }.orNone()
    fun Double?.with(unit: String) = this?.let { oneDecimal(it, locale) + unit }.orNone()
    return when (this) {
        ClusterWidget.SPEED -> car.speedKmh.with(" km/h")
        ClusterWidget.CLIMATE -> car.cabinTempC?.let(::degrees).orNone()
        ClusterWidget.BATTERY -> car.batterySoc.with("%")
        ClusterWidget.FUEL -> car.fuelPercent.with("%")
        ClusterWidget.RANGE -> car.wholeRangeKm.with(" km")
        ClusterWidget.MEDIA -> media.collectAsStateWithLifecycle().value.track?.let { it.title ?: it.source }.orNone()
        ClusterWidget.WEATHER -> weather.collectAsStateWithLifecycle().value.forecast?.tempC.with("°")
        // The lowest is the one to know.
        ClusterWidget.TYRES -> psi(car.tyreKpa?.takeIf { null !in it }?.minOf { it!! }).with(" psi")
        ClusterWidget.TRIP -> car.runKm.with(" km")
        ClusterWidget.CONSUMPTION -> car.last50Kwh.with(" kWh/100")
        ClusterWidget.BATTERY_MODE -> car.batteryMode?.let { stringResource(it.label) } ?: NONE
        ClusterWidget.REGEN -> car.regen?.let { stringResource(it.label) } ?: NONE
    }
}

internal val ClusterWidget.glyph
    get() = when (this) {
        ClusterWidget.SPEED -> DeckIcon.DRIVE_MODE
        ClusterWidget.CLIMATE -> DeckIcon.TEMPERATURE
        ClusterWidget.BATTERY -> DeckIcon.BATTERY
        ClusterWidget.FUEL -> DeckIcon.FUEL
        ClusterWidget.RANGE -> DeckIcon.NAVIGATE
        ClusterWidget.MEDIA -> DeckIcon.MUSIC
        ClusterWidget.WEATHER -> DeckIcon.PARTLY_CLOUDY
        ClusterWidget.TYRES -> DeckIcon.TYRE
        ClusterWidget.TRIP -> DeckIcon.TRIP
        ClusterWidget.CONSUMPTION -> DeckIcon.CHARGE
        ClusterWidget.BATTERY_MODE -> DeckIcon.BATTERY_MODE
        ClusterWidget.REGEN -> DeckIcon.REGEN
    }
