package com.carlosrpg.cardeck.cluster

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.orNone
import com.carlosrpg.cardeck.model.ClusterLayout
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Stepper
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Words
import kotlin.math.roundToInt

/**
 * What the instrument cluster shows, over a picture of it with the car's own values. A tap on a source puts it on the cluster. Widgets
 * are dragged in the picture, and pulled larger or smaller by a corner; the cluster itself follows the finger through [preview].
 */
@Composable
internal fun ClusterPage(
    config: DeckConfig, actions: CardActions, state: ClusterState = ClusterState(), show: (ClusterView) -> Unit = {},
    moving: Boolean = false, preview: (ClusterLayout?) -> Unit = {}, set: ((DeckConfig) -> DeckConfig) -> Unit,
) {
    // Saved when the finger lets go. It stays until the saved one comes back, or the widget would jump for a moment.
    var draft by remember { mutableStateOf<ClusterLayout?>(null) }
    val tell by rememberUpdatedState(preview)
    fun follow(layout: ClusterLayout?) {
        draft = layout
        tell(layout)
    }
    LaunchedEffect(config.clusterLayout) { follow(null) }
    DisposableEffect(Unit) { onDispose { tell(null) } }
    val layout = draft ?: config.clusterLayout
    val save = { it: ClusterLayout -> set { all -> all.copy(clusterLayout = it) } }
    var selected by remember { mutableStateOf<ClusterWidget?>(null) }
    val map = config.cluster == ClusterView.WAZE || config.cluster == ClusterView.GOOGLE_MAPS
    val widgets = config.cluster == ClusterView.WIDGETS || map && config.clusterWidgets
    SheetFrame(stringResource(R.string.cluster_title), Modifier.fillMaxSize(), actions::goBack) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val picture = @Composable {
                ClusterStatus(state, config.cluster, show)
                Preview(config.cluster, actions) {
                    if (widgets) Placing(layout, actions, !moving, selected, { selected = it }, ::follow, save)
                }
                if (widgets) {
                    Words(stringResource(if (moving) R.string.cluster_moving else R.string.cluster_how), color = DeckTheme.colors.muted)
                    WidgetSize(layout, selected, save)
                }
            }
            val sources = @Composable { columns: Int ->
                VIEWS.chunked(columns).forEach { views ->
                    Row(horizontalArrangement = spacedBy(Space.gap)) {
                        views.forEach { (view, icon, name) ->
                            Tile(
                                stringResource(name), Modifier.weight(1f).height(124.dp), view == config.cluster,
                                onClick = {
                                    set { it.copy(cluster = view) }
                                    show(view)
                                },
                            ) { Glyph(icon, size = 36) }
                        }
                    }
                }
            }
            val over = @Composable {
                if (map) ToggleRow(stringResource(R.string.cluster_over), config.clusterWidgets, filled = true) { on ->
                    set { it.copy(clusterWidgets = on) }
                }
            }
            val what = @Composable {
                if (widgets) Choose(layout) { widget ->
                    val there = layout[widget] != null
                    selected = widget.takeIf { !there }
                    save(if (there) layout.without(widget) else layout.withAdded(widget))
                }
            }
            if (maxWidth >= 900.dp) Row(Modifier.fillMaxSize(), spacedBy(24.dp)) {
                Column(Modifier.weight(1.3f).fillMaxHeight().verticalScroll(rememberScrollState()), spacedBy(Space.gap)) {
                    picture()
                    over()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), spacedBy(Space.gap)) {
                    sources(2)
                    what()
                }
            } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), spacedBy(Space.gap)) {
                picture()
                sources(VIEWS.size)
                over()
                what()
            }
        }
    }
}

private val VIEWS = listOf(
    Triple(ClusterView.CAR, DeckIcon.CLUSTER, R.string.cluster_car), Triple(ClusterView.WAZE, DeckIcon.NAVIGATE, R.string.cluster_waze),
    Triple(ClusterView.GOOGLE_MAPS, DeckIcon.PIN, R.string.cluster_google_maps),
    Triple(ClusterView.WIDGETS, DeckIcon.WIDGETS, R.string.cluster_widgets),
)

/** Every widget, lit while it is on the cluster. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choose(layout: ClusterLayout, onTap: (ClusterWidget) -> Unit) = Column(verticalArrangement = spacedBy(Space.gap)) {
    Words(stringResource(R.string.cluster_which), size = 20, bold = true, color = DeckTheme.colors.muted)
    FlowRow(horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp)) {
        ClusterWidget.entries.forEach { widget ->
            val on = layout[widget] != null
            BigButton(stringResource(widget.title), Modifier.semantics { selected = on }, main = on, icon = widget.glyph) {
                onTap(widget)
            }
        }
    }
}

/** Of the [selected] widget, or of all. */
@Composable
private fun WidgetSize(layout: ClusterLayout, selected: ClusterWidget?, save: (ClusterLayout) -> Unit) {
    val one = layout[selected]
    val scale = one?.scale ?: layout.scale
    val label =
        if (one == null) stringResource(R.string.cluster_size_all) else stringResource(R.string.cluster_size, stringResource(one.widget.title))
    val turn = { by: Int -> save(layout.resized(one?.widget, ((scale * 10).roundToInt() + by) / 10f)) }
    Row(horizontalArrangement = spacedBy(Space.gap), verticalAlignment = Alignment.CenterVertically) {
        Words(label, Modifier.weight(1f), size = 20, bold = true)
        Stepper(
            "${(scale * 100).roundToInt()}%", label, Modifier.width(264.dp), canLess = scale > ClusterLayout.SCALES.start,
            canMore = scale < ClusterLayout.SCALES.endInclusive, onLess = { turn(-1) }, onMore = { turn(1) },
        )
    }
}

// The picture. Its colours are those of a cluster, which is dark in every skin.

private val Glass = Color(0xFF070A0D)
private val Ink = Color(0xFFEEF3F5)
private val Dim = Color(0xFFA9B4BC)
private val Road = Color(0xFF2C3640)
private val Way = Color(0xFF4D9BFF)

/** The cluster is 1920 x 720. */
@Composable
private fun Preview(view: ClusterView, actions: CardActions, widgets: @Composable () -> Unit) {
    val picture = stringResource(R.string.cluster_picture)
    val map = view == ClusterView.WAZE || view == ClusterView.GOOGLE_MAPS
    Box(
        Modifier.fillMaxWidth().aspectRatio(8 / 3f).clip(RoundedCornerShape(24.dp)).background(Glass)
            .semantics { contentDescription = picture }.drawBehind {
                if (map) roads()
                // What the car shows of it, about.
                val oval = Size(size.width * .8f, size.height)
                if (view != ClusterView.CAR) drawOval(Road, Offset(size.width * .1f, 0f), oval, style = Stroke(2f))
            },
    ) { if (view == ClusterView.CAR) CarPanel(actions.car.shown(*CLUSTER_GROUPS)) else widgets() }
}

/** The widgets in the picture. Only while [still] can they be moved. */
@Composable
private fun Placing(
    layout: ClusterLayout, actions: CardActions, still: Boolean, selected: ClusterWidget?, select: (ClusterWidget?) -> Unit,
    follow: (ClusterLayout?) -> Unit, save: (ClusterLayout) -> Unit,
) {
    val places = remember { mutableStateMapOf<ClusterWidget, Rect>() }
    val latest by rememberUpdatedState(layout)
    val chosen by rememberUpdatedState(selected.takeIf { layout[it] != null })
    val onSelect by rememberUpdatedState(select)
    val onFollow by rememberUpdatedState(follow)
    val onSave by rememberUpdatedState(save)
    val touch = if (!still) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val corner = chosen?.let { places[it] }?.cornerAt(down.position, CORNER.toPx())
            val widget = if (corner != null) chosen else {
                latest.placed.lastOrNull { places[it.widget]?.inflate(BESIDE.toPx())?.contains(down.position) == true }?.widget
            }
            if (widget == null) {
                // The page may be scrolled from here.
                if (waitForUpOrCancellation() != null) onSelect(null)
                return@awaitEachGesture
            }
            onSelect(widget)
            val from = latest
            val box = places.getValue(widget)
            var moved = from
            fun move(finger: Offset) {
                val by = finger - down.position
                moved = if (corner == null) {
                    (box.center + by).let { from.with(widget, it.x / size.width, it.y / size.height) }
                } else {
                    val scale = from[widget]!!.scale
                    val limits = ClusterLayout.SCALES.run { start / scale..endInclusive / scale }
                    val (times, centre) = box.pulled(corner, by, limits)
                    from.resized(widget, scale * times, centre.x / size.width, centre.y / size.height)
                }
                onFollow(moved)
            }
            val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
            move(start.position)
            var done = false
            try {
                done = drag(down.id) {
                    it.consume()
                    move(it.position)
                }
            } finally {
                // Taken away by the camera, or by anything else that hides the deck: as if it had not been there.
                if (done && moved != from) onSave(moved) else onFollow(null)
            }
        }
    }
    ClusterWidgets(
        layout, actions.car.shown(*CLUSTER_GROUPS), actions.media, actions.weather,
        Modifier.fillMaxSize().then(touch).drawWithContent {
            drawContent()
            val box = chosen?.let { places[it] } ?: return@drawWithContent
            drawRect(Way, box.topLeft, box.size, style = Stroke(2.dp.toPx()))
            if (still) SIDES.forEach { drawCircle(Way, 8.dp.toPx(), box.corner(it)) }
        },
    ) { widget, at -> places[widget] = at }
}

/** How far from a corner a finger still takes it, and how far beside a widget it still picks that up. */
private val CORNER = 28.dp
private val BESIDE = 12.dp

/** The four corners: to which side of the centre each is. */
private val SIDES = listOf(Offset(-1f, -1f), Offset(1f, -1f), Offset(-1f, 1f), Offset(1f, 1f))

private fun Rect.corner(side: Offset) = center + Offset(side.x * width / 2, side.y * height / 2)

/** The corner of this box that [finger] takes, at most [reach] from it. The middle of a small box still moves it. */
internal fun Rect.cornerAt(finger: Offset, reach: Float): Offset? {
    if (Rect(center, minDimension * .3f).contains(finger)) return null
    val nearest = SIDES.minBy { (corner(it) - finger).getDistance() }
    return nearest.takeIf { (corner(it) - finger).getDistance() < reach }
}

/**
 * [side] of this box pulled [by], as with a window: the corner across stays, and so do the proportions.
 * How many times as large, and the centre.
 */
internal fun Rect.pulled(side: Offset, by: Offset, limits: ClosedFloatingPointRange<Float>): Pair<Float, Offset> {
    val times = maxOf(1 + by.x * side.x / width, 1 + by.y * side.y / height).coerceIn(limits)
    return times to corner(-side) + Offset(side.x * width, side.y * height) * (times / 2)
}

/** As in the prototype: the speed at the left and the range at the right. */
@Composable
private fun CarPanel(car: CarState) = Row(
    Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp), Arrangement.SpaceBetween, Alignment.Bottom,
) {
    Column {
        Numeral(car.speedKmh.orNone(), 56, color = Ink)
        Words("km/h", size = 16, color = Dim)
    }
    Column(horizontalAlignment = Alignment.End) {
        Numeral(car.wholeRangeKm.orNone(), 56, color = Ink)
        Words(stringResource(R.string.cluster_range), size = 16, color = Dim)
    }
}

private val ClusterWidget.title
    get() = when (this) {
        ClusterWidget.SPEED -> R.string.car_speed
        ClusterWidget.CLIMATE -> R.string.car_temp
        ClusterWidget.BATTERY -> R.string.car_soc
        ClusterWidget.FUEL -> R.string.car_fuel
        ClusterWidget.RANGE -> R.string.card_autonomy
        ClusterWidget.MEDIA -> R.string.card_media
        ClusterWidget.WEATHER -> R.string.card_weather
        ClusterWidget.TYRES -> R.string.card_tyres
        ClusterWidget.TRIP -> R.string.card_trips
        ClusterWidget.CONSUMPTION -> R.string.card_consumption
        ClusterWidget.BATTERY_MODE -> R.string.car_battery_mode
        ClusterWidget.REGEN -> R.string.car_regen
    }

/** On the prototype's 960 x 360. */
private fun DrawScope.roads() = scale(size.width / 960, size.width / 960, Offset.Zero) {
    fun line(vararg points: Int) = Path().apply {
        moveTo(points[0].toFloat(), points[1].toFloat())
        for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i + 1].toFloat())
    }
    listOf(line(-20, 250, 980, 120), line(300, -20, 420, 380), line(640, -20, 760, 380), line(-20, 60, 980, -40))
        .forEach { drawPath(it, Road, style = Stroke(16f)) }
    drawPath(line(440, 380, 352, 80, 640, 36), Way, style = Stroke(14f, join = StrokeJoin.Round))
}
