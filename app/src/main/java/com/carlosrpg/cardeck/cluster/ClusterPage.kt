package com.carlosrpg.cardeck.cluster

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.car.label
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.oneDecimal
import com.carlosrpg.cardeck.cards.orNone
import com.carlosrpg.cardeck.cards.psi
import com.carlosrpg.cardeck.cards.totalRange
import com.carlosrpg.cardeck.model.CLUSTER_SIDE
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.NONE
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press
import java.util.Locale

/**
 * What the instrument cluster shows, over a picture of it with the car's own values. **Nothing reaches the cluster yet**: the choices are
 * kept, and the page says so. With widgets a tap on a place of the picture chooses it, and the list below what goes there.
 */
@Composable
internal fun ClusterPage(config: DeckConfig, actions: CardActions, set: ((DeckConfig) -> DeckConfig) -> Unit) {
    var place by remember { mutableIntStateOf(CLUSTER_SIDE) }
    val map = config.cluster == ClusterView.WAZE || config.cluster == ClusterView.GOOGLE_MAPS
    val widgets = config.cluster == ClusterView.WIDGETS || map && config.clusterWidgets
    SheetFrame(stringResource(R.string.cluster_title), Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val choice = @Composable { modifier: Modifier ->
                Column(modifier, spacedBy(Space.gap)) {
                    Words(stringResource(R.string.cluster_not_ready), color = DeckTheme.colors.warning, bold = true)
                    Preview(config, actions, if (widgets) place else null) { place = it }
                    Row(horizontalArrangement = spacedBy(Space.gap)) {
                        VIEWS.forEach { (view, icon, name) ->
                            Tile(
                                stringResource(name), Modifier.weight(1f).height(124.dp), view == config.cluster,
                                onClick = { set { it.copy(cluster = view) } },
                            ) { Glyph(icon, size = 36) }
                        }
                    }
                    if (map) ToggleRow(stringResource(R.string.cluster_over), config.clusterWidgets, filled = true) { on ->
                        set { it.copy(clusterWidgets = on) }
                    }
                }
            }
            val what = @Composable { if (widgets) Choose(config.clusterPlaces, place, set) }
            if (maxWidth >= 900.dp) Row(Modifier.fillMaxSize(), spacedBy(24.dp)) {
                choice(Modifier.weight(1.3f).fillMaxHeight().verticalScroll(rememberScrollState()))
                // Also when it is empty, or the picture would change its size.
                Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { what() }
            } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), spacedBy(18.dp)) {
                choice(Modifier.fillMaxWidth())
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

private val PLACES = listOf(
    R.string.cluster_left_top, R.string.cluster_left_middle, R.string.cluster_left_bottom,
    R.string.cluster_right_top, R.string.cluster_right_middle, R.string.cluster_right_bottom,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choose(places: List<ClusterWidget?>, place: Int, set: ((DeckConfig) -> DeckConfig) -> Unit) = Column(
    verticalArrangement = spacedBy(Space.gap),
) {
    Words(stringResource(PLACES[place]), size = 20, bold = true, color = DeckTheme.colors.muted)
    FlowRow(horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp)) {
        (listOf(null) + ClusterWidget.entries).forEach { widget ->
            BigButton(
                stringResource(widget?.name() ?: R.string.cluster_empty), main = widget == places[place], icon = widget?.icon(),
            ) { set { it.placeWidget(place, widget) } }
        }
    }
}

// The picture. Its colours are those of a cluster, which is dark in every skin.

private val Glass = Color(0xFF070A0D)
private val Ink = Color(0xFFEEF3F5)
private val Dim = Color(0xFFA9B4BC)
private val Road = Color(0xFF2C3640)
private val Way = Color(0xFF4D9BFF)

/** The cluster is 1920 x 720. [chosen]: the place that is being chosen; null: there are no widgets. */
@Composable
private fun Preview(config: DeckConfig, actions: CardActions, chosen: Int?, onChoose: (Int) -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val picture = stringResource(R.string.cluster_picture)
    val map = config.cluster == ClusterView.WAZE || config.cluster == ClusterView.GOOGLE_MAPS
    val car = actions.car.shown(
        CarGroup.DRIVE, CarGroup.CLIMATE, CarGroup.ENERGY, CarGroup.TYRES, CarGroup.TRIP, CarGroup.LAST_50, CarGroup.MODES,
    )
    Box(
        Modifier.fillMaxWidth().aspectRatio(8 / 3f).clip(shape).background(Glass).semantics { contentDescription = picture }
            .drawBehind { if (map) roads() },
    ) {
        if (config.cluster == ClusterView.CAR) return@Box CarPanel(car)
        if (chosen == null) return@Box
        Row(Modifier.fillMaxSize().padding(8.dp), Arrangement.SpaceBetween) {
            config.clusterPlaces.chunked(CLUSTER_SIDE).forEachIndexed { side, widgets ->
                Column(Modifier.fillMaxWidth(if (side == 0) .27f else .37f).fillMaxHeight(), spacedBy(4.dp)) {
                    widgets.forEachIndexed { i, widget ->
                        val index = side * CLUSTER_SIDE + i
                        Place(widget, index == chosen, side == 1, car, actions, Modifier.weight(1f).fillMaxWidth(), PLACES[index]) {
                            onChoose(index)
                        }
                    }
                }
            }
        }
    }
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
        Numeral(car.range().orNone(), 56, color = Ink)
        Words(stringResource(R.string.cluster_range), size = 16, color = Dim)
    }
}

@Composable
private fun Place(
    widget: ClusterWidget?, chosen: Boolean, right: Boolean, car: CarState, actions: CardActions, modifier: Modifier, name: Int,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val where = stringResource(name)
    val fill = if (widget == null) Color.Transparent else Color(0xB0101820)
    Row(
        modifier.semantics { contentDescription = where }.press(shape, fill, role = Role.RadioButton, selected = chosen, onClick = onClick)
            .border(if (chosen) 3.dp else 1.dp, if (chosen) Way else Color(0x40EEF3F5), shape).padding(horizontal = 10.dp),
        spacedBy(8.dp, if (right) Alignment.End else Alignment.Start), Alignment.CenterVertically,
    ) {
        if (widget == null) return@Row Glyph(DeckIcon.PLUS, size = 20, color = Dim)
        Glyph(widget.icon(), size = 24, color = Dim)
        FittedWords(widget.value(car, actions), Modifier.weight(1f, fill = false), 21, bold = true, color = Ink)
    }
}

private fun CarState.range() = totalRange(electricRangeKm, fuelRangeKm, batterySoc, fuelPercent)

@Composable
private fun ClusterWidget.value(car: CarState, actions: CardActions): String {
    val locale = Locale.getDefault()
    fun Int?.with(unit: String) = this?.let { "$it$unit" }.orNone()
    fun Double?.with(unit: String) = this?.let { oneDecimal(it, locale) + unit }.orNone()
    return when (this) {
        ClusterWidget.SPEED -> car.speedKmh.with(" km/h")
        ClusterWidget.CLIMATE -> car.cabinTempC?.let(::degrees).orNone()
        ClusterWidget.BATTERY -> car.batterySoc.with("%")
        ClusterWidget.FUEL -> car.fuelPercent.with("%")
        ClusterWidget.RANGE -> car.range().with(" km")
        ClusterWidget.MEDIA -> actions.media.collectAsStateWithLifecycle().value.track?.let { it.title ?: it.source }.orNone()
        ClusterWidget.WEATHER -> actions.weather.collectAsStateWithLifecycle().value.forecast?.tempC.with("°")
        // The lowest is the one to know.
        ClusterWidget.TYRES -> psi(car.tyreKpa?.takeIf { null !in it }?.minOf { it!! }).with(" psi")
        ClusterWidget.TRIP -> car.runKm.with(" km")
        ClusterWidget.CONSUMPTION -> car.last50Kwh.with(" kWh/100")
        ClusterWidget.BATTERY_MODE -> car.batteryMode?.let { stringResource(it.label) } ?: NONE
        ClusterWidget.REGEN -> car.regen?.let { stringResource(it.label) } ?: NONE
    }
}

private fun ClusterWidget.name() = when (this) {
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

private fun ClusterWidget.icon() = when (this) {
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
