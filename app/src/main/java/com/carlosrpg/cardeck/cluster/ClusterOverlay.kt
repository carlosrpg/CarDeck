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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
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
import com.carlosrpg.cardeck.model.ClusterLayout
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.NONE
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.weather.WeatherState
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the widgets show. [config] is null until the user's file is read. */
class ClusterFeeds(
    val config: StateFlow<DeckConfig?>, val car: CarRepository, val media: StateFlow<MediaState>, val weather: StateFlow<WeatherState>,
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

/** Of the car. A unit of the widgets is a pixel there. */
internal const val CLUSTER_WIDTH = 1920
internal const val CLUSTER_HEIGHT = 720

@Composable
private fun Widgets(feeds: ClusterFeeds, state: StateFlow<ClusterState>) {
    val config = feeds.config.collectAsStateWithLifecycle().value ?: return
    val draft by feeds.draft.collectAsStateWithLifecycle()
    val cluster by state.collectAsStateWithLifecycle()
    val car = feeds.car.shown(*CLUSTER_GROUPS)
    DeckTheme(config.skin, dark = true) {
        // Without a map, black: a window that Google Maps has opened there by itself may be behind.
        val ground = if (cluster.shown == ClusterView.WIDGETS) Color.Black else Color.Transparent
        ClusterWidgets(draft ?: config.clusterLayout, car, feeds.media, feeds.weather, Modifier.fillMaxSize().background(ground))
    }
}

/** The widgets as they are on the cluster, for the cluster itself and for its picture. [onPlaced]: where each is, in pixels of this. */
@Composable
internal fun ClusterWidgets(
    layout: ClusterLayout, car: CarState, media: StateFlow<MediaState>, weather: StateFlow<WeatherState>, modifier: Modifier = Modifier,
    onPlaced: (ClusterWidget, Rect) -> Unit = { _, _ -> },
) = BoxWithConstraints(modifier) {
    layout.placed.forEach { at ->
        key(at.widget) {
            val unit = Density(constraints.maxWidth / CLUSTER_WIDTH.toFloat() * layout.scale * at.scale, 1f)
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
                CompositionLocalProvider(LocalDensity provides unit) {
                    Row(
                        Modifier.widthIn(max = if (at.widget == ClusterWidget.MEDIA) 320.dp else 430.dp).height(72.dp)
                            .background(Color(0xB0101820), RoundedCornerShape(18.dp)).padding(horizontal = 18.dp),
                        spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Glyph(at.widget.glyph, size = 40, color = Color(0xFFA9B4BC))
                        Words(at.widget.text(car, media, weather), size = 38, bold = true, color = Color(0xFFEEF3F5), maxLines = 1)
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
