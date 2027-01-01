package com.carlosrpg.cardeck.cluster

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.orNone
import com.carlosrpg.cardeck.model.ClusterLayout
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckSlider
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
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
    var held by remember { mutableStateOf<Held?>(null) }
    /** The picture, in the window. */
    var canvas by remember { mutableStateOf(Rect.Zero) }
    var corner by remember { mutableStateOf(Offset.Zero) }
    val data = clusterData(actions.car, actions.media, actions.weather, actions.trips.state)
    val map = config.cluster == ClusterView.WAZE || config.cluster == ClusterView.GOOGLE_MAPS
    val widgets = config.cluster == ClusterView.WIDGETS || map && config.clusterWidgets
    SheetFrame(stringResource(R.string.cluster_title), Modifier.fillMaxSize(), actions::goBack) {
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { corner = it.positionInRoot() }) {
            val wide = maxWidth >= 900.dp
            val picture = @Composable {
                ClusterStatus(state, config.cluster, show)
                val place = Modifier.onGloballyPositioned { canvas = Rect(it.positionInRoot(), it.size.toSize()) }
                Preview(config.cluster, data.car, place) {
                    if (widgets) Placing(
                        layout, data, !moving, selected, { selected = it }, { held = it?.copy(at = it.at + canvas.topLeft) },
                        ::follow, save,
                    )
                }
                if (widgets) {
                    Words(stringResource(if (moving) R.string.cluster_moving else R.string.cluster_how), color = DeckTheme.colors.muted)
                    WidgetSize(layout, selected, !moving, ::follow, save)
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
                if (widgets) Tray(layout, data, !moving, wide, canvas, { selected = it }, { held = it }, ::follow, save)
            }
            if (wide) Row(Modifier.fillMaxSize(), spacedBy(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), spacedBy(Space.gap)) {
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
            held?.let { Lifted(it, it.at - corner, canvas.width * layout.scale, data) }
        }
    }
}

private val VIEWS = listOf(
    Triple(ClusterView.CAR, DeckIcon.CLUSTER, R.string.cluster_car), Triple(ClusterView.WAZE, DeckIcon.NAVIGATE, R.string.cluster_waze),
    Triple(ClusterView.GOOGLE_MAPS, DeckIcon.PIN, R.string.cluster_google_maps),
    Triple(ClusterView.WIDGETS, DeckIcon.WIDGETS, R.string.cluster_widgets),
)

/** A widget under the finger while it is off the picture, with its centre [at]: let go there, it is off the cluster. */
private data class Held(val widget: ClusterWidget, val at: Offset, val scale: Float)

/** [widget] carried by its centre over the picture, where it is placed, or off it, where it is taken out of [from]. */
private class Carried(private val widget: ClusterWidget, private val from: ClusterLayout, private var entered: Boolean) {
    /** Null while the finger has changed nothing: one that came from the widget's tile may be only passing over it. */
    var layout: ClusterLayout? = null
        private set

    /** What to draw under the finger. */
    fun to(centre: Offset, picture: Size): Held? {
        val inside = picture.toRect().contains(centre)
        entered = entered || inside
        if (entered) layout =
            if (inside) from.with(widget, centre.x / picture.width, centre.y / picture.height) else from.without(widget)
        return Held(widget, centre, from[widget]?.scale ?: 1f).takeIf { !inside }
    }
}

@Composable
private fun Lifted(held: Held, at: Offset, width: Float, data: ClusterData) = Box(
    Modifier.layout { measurable, room ->
        val it = measurable.measure(room.copy(minWidth = 0, minHeight = 0))
        layout(0, 0) { it.place((at.x - it.width / 2).roundToInt(), (at.y - it.height / 2).roundToInt()) }
    }.alpha(.6f),
) { WidgetIn(width * held.scale, held.widget, data) }

/** Every widget as it looks on the cluster, lit while it is there. Dragged to the picture or tapped. */
@Composable
private fun Tray(
    layout: ClusterLayout, data: ClusterData, still: Boolean, wide: Boolean, canvas: Rect, select: (ClusterWidget?) -> Unit,
    hold: (Held?) -> Unit, follow: (ClusterLayout?) -> Unit, save: (ClusterLayout) -> Unit,
) = Column(verticalArrangement = spacedBy(Space.gap)) {
    /** The usual ones, as parts of the cluster's. */
    val sizes = remember { HashMap<ClusterWidget, Pair<Float, Float>>() }
    Words(stringResource(R.string.cluster_which), size = 20, bold = true, color = DeckTheme.colors.muted)
    ClusterWidget.entries.chunked(TILES).forEach { row ->
        Row(horizontalArrangement = spacedBy(Space.gap)) {
            row.forEach { widget ->
                val on = layout[widget] != null
                val drag = Modifier.carriedFrom(widget, layout, still, wide, canvas, select, hold, follow, save)
                WidgetTile(widget, on, data, { sizes[widget] = it }, Modifier.weight(1f), drag) {
                    select(widget.takeIf { !on })
                    save(if (on) layout.without(widget) else layout.withAdded(widget) { sizes[it] ?: (0f to 0f) })
                }
            }
            repeat(TILES - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private const val TILES = 4

/** A drag from the widget's tile. Beside the picture, one up or down scrolls the page. */
@Composable
private fun Modifier.carriedFrom(
    widget: ClusterWidget, layout: ClusterLayout, still: Boolean, wide: Boolean, canvas: Rect, select: (ClusterWidget?) -> Unit,
    hold: (Held?) -> Unit, follow: (ClusterLayout?) -> Unit, save: (ClusterLayout) -> Unit,
): Modifier {
    val latest by rememberUpdatedState(layout)
    val picture by rememberUpdatedState(canvas)
    val onSelect by rememberUpdatedState(select)
    val onHold by rememberUpdatedState(hold)
    val onFollow by rememberUpdatedState(follow)
    val onSave by rememberUpdatedState(save)
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInRoot() }.then(if (!still) Modifier else Modifier.pointerInput(wide) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = if (wide) awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            else awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            if (start == null) return@awaitEachGesture
            onSelect(widget)
            val carried = Carried(widget, latest, entered = false)
            fun move(finger: Offset) {
                val at = origin + finger
                onHold(carried.to(at - picture.topLeft, picture.size)?.copy(at = at))
                carried.layout?.let { onFollow(it) }
            }
            var done = false
            try {
                move(start.position)
                done = drag(down.id) {
                    it.consume()
                    move(it.position)
                }
            } finally {
                onHold(null)
                carried.layout?.let { if (done) onSave(it) else onFollow(null) }
            }
        }
    })
}

/** QuickSettings' tile, dark in every skin: the widgets are drawn for a cluster. */
@Composable
private fun WidgetTile(
    widget: ClusterWidget, on: Boolean, data: ClusterData, measured: (Pair<Float, Float>) -> Unit, modifier: Modifier, drag: Modifier,
    onTap: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.height(136.dp).clip(shape).background(Color(0xFF0B1018))
            .background(if (on) Paint.Energy.copy(alpha = .10f) else Color(0x0AFFFFFF))
            .border(1.dp, if (on) Paint.Energy.copy(alpha = .45f) else Color(0x14FFFFFF), shape)
            .toggleable(on, role = Role.Switch) { onTap() }.then(drag).padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().clearAndSetSemantics { }, Alignment.Center) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * widget.tileScale, 1f)) {
                val unit = LocalDensity.current.density
                Box(
                    Modifier.wrapContentSize(unbounded = true)
                        .onSizeChanged { measured(it.width / unit / WIDE to it.height / unit / HIGH) },
                ) { ClusterWidgetView(widget, data) }
            }
        }
        Words(stringResource(widget.title), size = 14, bold = true, color = if (on) Paint.Text else Paint.Muted, maxLines = 1)
    }
}

/** The larger ones smaller, to fit their tile. */
private val ClusterWidget.tileScale
    get() = when (this) {
        ClusterWidget.TRIP -> .7f
        ClusterWidget.TYRES, ClusterWidget.LAST_50 -> .78f
        ClusterWidget.MEDIA -> .85f
        else -> 1.05f
    }

/** Of the [selected] widget, or of all. */
@Composable
private fun WidgetSize(
    layout: ClusterLayout, selected: ClusterWidget?, still: Boolean, follow: (ClusterLayout?) -> Unit, save: (ClusterLayout) -> Unit,
) {
    val one = layout[selected]
    val scale = one?.scale ?: layout.scale
    val name = one?.let { stringResource(it.widget.title) }
    val label = if (name == null) stringResource(R.string.cluster_size_all) else stringResource(R.string.cluster_size, name)
    val (least, most) = ClusterLayout.SCALES.run { start to endInclusive }
    fun at(share: Float) = layout.resized(one?.widget, ((least + share * (most - least)) * 10).roundToInt() / 10f)
    Row(horizontalArrangement = spacedBy(Space.gap), verticalAlignment = Alignment.CenterVertically) {
        Words(label, size = 18, bold = true)
        DeckSlider(
            (scale - least) / (most - least), label, Modifier.weight(1f), still, onMove = { share -> follow(share?.let(::at)) },
        ) {
            follow(at(it))
            save(at(it))
        }
        Words("${(scale * 100).roundToInt()}%", size = 18, color = DeckTheme.colors.muted)
    }
}

// The picture. Its colours are those of a cluster, which is dark in every skin.

private val Ink = Color(0xFFEEF3F5)
private val Dim = Color(0xFFA9B4BC)

/** The cluster is 1920 x 720. */
@Composable
private fun Preview(view: ClusterView, car: CarState, modifier: Modifier, widgets: @Composable () -> Unit) {
    val picture = stringResource(R.string.cluster_picture)
    Box(
        modifier.fillMaxWidth().aspectRatio(8 / 3f).clip(RoundedCornerShape(24.dp)).background(Color(0xFF05070B))
            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(24.dp)).semantics { contentDescription = picture }
            .drawBehind { if (view != ClusterView.CAR) backdrop(map = view != ClusterView.WIDGETS) },
    ) { if (view == ClusterView.CAR) CarPanel(car) else widgets() }
}

/** The part of the cluster that the car leaves, about: an oval. With roads in it for a [map]. */
private fun DrawScope.backdrop(map: Boolean) {
    val (w, h) = size
    val oval = Path().apply { addOval(Rect(Offset(w * .1f, 0f), Size(w * .8f, h))) }
    drawPath(oval, Color(0xFF141C27))
    if (map) clipPath(oval) {
        val way = Path().apply {
            moveTo(w * .5f, h)
            lineTo(w * .5f, h * .45f)
            quadraticTo(w * .5f, h * .25f, w * .62f, h * .2f)
            lineTo(w, h * .05f)
        }
        drawLine(Color(0xFF1E2937), Offset(0f, h * .62f), Offset(w, h * .5f), h * .035f)
        drawLine(Color(0xFF1E2937), Offset(w * .3f, 0f), Offset(w * .36f, h), h * .025f)
        drawPath(way, Color(0xFF263447), style = Stroke(h * .06f))
        drawPath(way, Paint.Route.copy(alpha = .55f), style = Stroke(h * .022f))
    }
    drawPath(oval, Color(0x33FFFFFF), style = Stroke(1.dp.toPx()))
}

/** The widgets in the picture. Only while [still] can they be moved. */
@Composable
private fun Placing(
    layout: ClusterLayout, data: ClusterData, still: Boolean, selected: ClusterWidget?, select: (ClusterWidget?) -> Unit,
    hold: (Held?) -> Unit, follow: (ClusterLayout?) -> Unit, save: (ClusterLayout) -> Unit,
) {
    val places = remember { mutableStateMapOf<ClusterWidget, Rect>() }
    val latest by rememberUpdatedState(layout)
    val chosen by rememberUpdatedState(selected.takeIf { layout[it] != null })
    val onSelect by rememberUpdatedState(select)
    val onHold by rememberUpdatedState(hold)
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
            val carried = Carried(widget, from, entered = true)
            var moved = from
            fun move(finger: Offset) {
                val by = finger - down.position
                moved = if (corner == null) {
                    onHold(carried.to(box.center + by, size.toSize()))
                    carried.layout ?: from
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
                onHold(null)
                // Taken away by the camera, or by anything else that hides the deck: as if it had not been there.
                if (done && moved != from) onSave(moved) else onFollow(null)
            }
        }
    }
    ClusterWidgets(
        layout, data,
        Modifier.fillMaxSize().then(touch).drawWithContent {
            drawContent()
            val box = chosen?.let { places[it] } ?: return@drawWithContent
            drawRect(Paint.Energy, box.topLeft, box.size, style = Stroke(2.dp.toPx()))
            if (still) SIDES.forEach {
                drawCircle(Color(0xFF05070B), 9.dp.toPx(), box.corner(it))
                drawCircle(Paint.Energy, 7.dp.toPx(), box.corner(it))
            }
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
