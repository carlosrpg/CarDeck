package com.carlosrpg.cardeck.cluster

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.RegenLevel
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.cards.oneDecimal
import com.carlosrpg.cardeck.cards.psi
import com.carlosrpg.cardeck.media.Track
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.NONE
import com.carlosrpg.cardeck.trip.Trip
import com.carlosrpg.cardeck.weather.Forecast
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The widgets are QuickSettings' own, drawing for drawing: whoever uses both apps finds the same thing on the cluster.

/** What the widgets show. [trip]: the one under way. */
internal class ClusterData(val car: CarState, val trip: Trip?, val forecast: Forecast?, val track: Track?)

/** QuickSettings' colours, in every skin. */
internal object Paint {
    val Text = Color(0xFFEEF2F7)
    val TextSoft = Color(0xFFC6D0DC)
    val Muted = Color(0xFF9AA6B6)
    val Dim = Color(0xFF6B7686)
    val Cool = Color(0xFF2F6BFF)
    val Mid = Color(0xFF8A7BBF)
    val Warm = Color(0xFFFF7A2E)
    val Energy = Color(0xFF3DDC97)
    val Low = Color(0xFFFFB547)
    val Critical = Color(0xFFFF5A5F)
    val Fuel = Color(0xFFF2B84B)
    val Route = Color(0xFF4DA3FF)

    fun charge(soc: Int?) = when {
        soc == null -> Muted
        soc < 15 -> Critical
        soc < 30 -> Low
        else -> Energy
    }

    /** From blue at the lowest setting, through the middle at the outside temperature, to orange at the highest. */
    fun temperature(celsius: Int?, outsideC: Int?): Color {
        val outside = (outsideC ?: 25).coerceIn(CabinTempSpec.MIN, CabinTempSpec.MAX)
        val c = (celsius ?: outside).coerceIn(CabinTempSpec.MIN, CabinTempSpec.MAX)
        return when {
            c < outside -> lerp(Cool, Mid, (c - CabinTempSpec.MIN) / (outside - CabinTempSpec.MIN).toFloat())
            c > outside -> lerp(Mid, Warm, (c - outside) / (CabinTempSpec.MAX - outside).toFloat())
            else -> Mid
        }
    }
}

private const val BOLT = "M13 3L5 13.5h6L11 21l8-10.5h-6z"
private const val NOTE = "M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0M20 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0"
private const val THERMOMETER = "M14 14.76V3.5a2 2 0 0 0-4 0v11.26a4 4 0 1 0 4 0zM12 10v5.5"
private const val CONDITIONER = "M5 3h14a3 3 0 0 1 3 3v3a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3zM5.5 8.5h13" +
    "M12 14v7M8 14c0 3-1.3 5.3-3.6 7M16 14c0 3 1.3 5.3 3.6 7"

@Composable
internal fun ClusterWidgetView(widget: ClusterWidget, data: ClusterData) {
    val car = data.car
    val trip = data.trip
    val locale = Locale.getDefault()
    when (widget) {
        ClusterWidget.TRIP -> Card {
            Column(verticalArrangement = spacedBy(3.dp)) {
                UnitText(stringResource(R.string.cluster_trip_label))
                Line(DeckIcon.TRIP.path, Paint.Route, oneDecimal(trip?.km, locale), "km") {
                    val time = trip?.let { hoursMinutes(it.endMs - it.startMs) } ?: NONE
                    Value(time, 21.sp, modifier = Modifier.padding(start = 6.dp).alignByBaseline())
                    UnitText("h", Modifier.alignByBaseline())
                }
                Line(BOLT, Paint.Energy, oneDecimal(trip?.kwhPer100, locale), "kWh/100 km")
                Line(DeckIcon.FUEL.path, Paint.Fuel, oneDecimal(trip?.kmPerL, locale), "km/L")
            }
        }
        ClusterWidget.LAST_50 -> Card {
            Column(verticalArrangement = spacedBy(3.dp)) {
                UnitText(stringResource(R.string.cluster_last_50))
                Line(BOLT, Paint.Energy, oneDecimal(car.last50Kwh, locale), "kWh/100 km")
                // None burnt is no km/L at all.
                Line(DeckIcon.FUEL.path, Paint.Fuel, oneDecimal(car.last50Fuel?.takeIf { it > 0 }?.let { 100 / it }, locale), "km/L")
            }
        }
        // Forced holds a charge: its target lies over the icon. The space is the same in every mode.
        ClusterWidget.BATTERY_MODE -> Overlapped({
            Mark(car.batteryMode.path, if (car.batteryMode == null) Paint.Dim else Paint.Energy, 40.dp)
        }) { if (car.batteryMode == BatteryMode.FORCED) car.holdTarget?.let { Value("$it%", 19.sp) } }
        ClusterWidget.REGEN -> Badge { RegenDial(car.regen) }
        ClusterWidget.ASSIST -> Assists(car)
        ClusterWidget.TYRES -> Tyres(car.tyreKpa, car.tyreAlerts, locale)
        ClusterWidget.AC_TEMP -> AcTemp(car)
        ClusterWidget.FAN -> Fan(car)
        // The car's own sensor for the temperature; the forecast knows the sky.
        ClusterWidget.WEATHER -> Overlapped({
            data.forecast?.let { ClusterSky(it.sky, it.isDay, 44.dp) }
                ?: Mark(THERMOMETER, Paint.Warm, 30.dp, Modifier.padding(start = 4.dp, top = 2.dp))
        }) { Value((car.outsideTempC ?: data.forecast?.tempC)?.let { "$it°" } ?: NONE, 19.sp) }
        ClusterWidget.BATTERY ->
            Reading(DeckIcon.BATTERY, Paint.charge(car.batterySoc), car.batterySoc?.let { "$it%" }, car.electricRangeKm?.let { "$it km" })
        ClusterWidget.FUEL -> Reading(DeckIcon.FUEL, Paint.Fuel, car.fuelPercent?.let { "$it%" }, car.fuelRangeKm?.let { "$it km" })
        ClusterWidget.RANGE -> Reading(DeckIcon.LANE, Paint.TextSoft, car.wholeRangeKm?.toString(), "km")
        ClusterWidget.MEDIA -> Media(data.track)
    }
}

private val BatteryMode?.path
    get() = when (this) {
        BatteryMode.INITIAL -> DeckIcon.BATTERY_INITIAL
        BatteryMode.SMART -> DeckIcon.BATTERY_SMART
        BatteryMode.FORCED -> DeckIcon.BATTERY_FORCED
        null -> DeckIcon.BATTERY
    }.path

internal fun hoursMinutes(ms: Long): String = (ms / 60_000).let { "%d:%02d".format(Locale.ROOT, it / 60, it % 60) }

/** [path]: of 24 x 24 units, as a round line [stroke] of them wide. */
@Composable
private fun Mark(path: String, tint: Color, size: Dp, modifier: Modifier = Modifier, stroke: Float = 2f) {
    val parsed = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24, pivot = Offset.Zero) {
            drawPath(parsed, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * The widgets have no background: everything they draw gets a thin dark edge and a soft shadow of its own shape instead, which reads over
 * a map by day as over one by night. Drawn from a copy of the content, since blurring needs Android 12.
 */
@Composable
private fun Modifier.outlined(): Modifier {
    // One layer per ring: a layer's opacity is the same everywhere it is drawn in a frame.
    val made = RINGS.map { rememberGraphicsLayer() }
    // One list for good: a new one would draw everything again on each recomposition.
    val layers = remember { made }
    return drawWithContent {
        RINGS.forEachIndexed { i, (radius, alpha) ->
            val shape = layers[i]
            shape.colorFilter = ColorFilter.tint(Color.Black)
            shape.alpha = alpha
            shape.record { this@drawWithContent.drawContent() }
            DIRECTIONS.forEach { (x, y) -> translate(x * radius.dp.toPx(), y * radius.dp.toPx()) { drawLayer(shape) } }
        }
        drawContent()
    }
}

/** From the soft shadow in to the edge: how far out, and how dark each of its copies is. */
private val RINGS = listOf(4f to .025f, 3f to .04f, 2f to .07f, 1f to .6f)
private val DIRECTIONS = List(16) { i -> (i * PI / 8).let { Offset(cos(it).toFloat(), sin(it).toFloat()) } }

/** A state told by its icon alone. */
@Composable
private fun Badge(icon: @Composable () -> Unit) = Box(Modifier.outlined().padding(4.dp)) { icon() }

/** More than one line. */
@Composable
private fun Card(content: @Composable () -> Unit) = Box(Modifier.outlined().padding(horizontal = 6.dp, vertical = 4.dp)) { content() }

/**
 * An icon with its [reading] over the lower right corner, in the same space whatever the reading is.
 * [margin] is room on the left for a second one, [left], over the other corner.
 */
@Composable
private fun Overlapped(
    icon: @Composable () -> Unit, margin: Dp = 0.dp, left: @Composable () -> Unit = {}, reading: @Composable () -> Unit,
) = Box(Modifier.padding(4.dp).size(56.dp + margin, 46.dp)) {
    // Each with its own edge, so the readings stand out from the icon; a single digit reaches it too.
    Box(Modifier.padding(start = margin).outlined()) { icon() }
    Box(Modifier.align(Alignment.BottomStart).outlined()) { left() }
    Box(Modifier.align(Alignment.BottomEnd).outlined().widthIn(min = 30.dp)) { reading() }
}

/** The temperature and the fan take the same space, with two zones or with one. */
private val CLIMATE_MARGIN = 13.dp

/** With the zones apart, the driver's on the left and the passenger's on the right. */
@Composable
private fun AcTemp(car: CarState) {
    val off = car.climateOn == false
    val color = if (off) Paint.Muted else Paint.Text
    fun text(c: Int?) = c?.let(::degrees) ?: NONE
    val dual = car.sync == false && car.passengerTempC != null
    Overlapped(
        { Mark(CONDITIONER, if (off) Paint.Muted else Paint.temperature(car.cabinTempC, car.outsideTempC), 40.dp) }, CLIMATE_MARGIN,
        left = { if (dual) Value(text(car.cabinTempC), 21.sp, color) },
    ) { if (dual) Value(text(car.passengerTempC), 21.sp, color) else Value(text(car.cabinTempC), 24.sp, color) }
}

@Composable
private fun Fan(car: CarState) {
    val level = if (car.climateOn == false) 0 else car.fanLevel ?: 0
    Overlapped({ FanMark(if (level > 0) Paint.Route else Paint.Muted) }, CLIMATE_MARGIN) {
        Value(if (car.fanLevel == null) NONE else "$level", 24.sp, if (level > 0) Paint.Text else Paint.Muted)
    }
}

@Composable
private fun FanMark(tint: Color) {
    val blade = remember { PathParser().parsePathString("M12 12C8.6 9.6 8.4 3 12.4 3C16.2 3 15.8 8 12 12z").toPath() }
    Canvas(Modifier.size(40.dp)) {
        scale(size.width / 24, pivot = Offset.Zero) {
            repeat(4) { i -> rotate(90f * i, Offset(12f, 12f)) { drawPath(blade, tint, style = Stroke(1.8f, join = StrokeJoin.Round)) } }
        }
    }
}

/** Green on, grey off, dimmer while the car gives no state. Each is sized by what its drawing spans, or their margins read as gaps. */
@Composable
private fun Assists(car: CarState) = Badge {
    Column(verticalArrangement = spacedBy(1.dp)) {
        Row(horizontalArrangement = spacedBy(3.dp)) {
            AssistMark(car.aeb, DeckIcon.BRAKE, 19.5f)
            AssistMark(car.collisionWarning?.let { it != FcwLevel.OFF }, DeckIcon.WARNING, 20f)
        }
        Row(horizontalArrangement = spacedBy(3.dp)) {
            AssistMark(car.autoHold, DeckIcon.AUTO_HOLD, 16f)
            AssistMark(car.laneKeep, DeckIcon.LANE, 18f)
        }
    }
}

/** [span]: what the drawing takes of its 24 units. */
@Composable
private fun AssistMark(on: Boolean?, icon: DeckIcon, span: Float) = Box(Modifier.size(29.dp), Alignment.Center) {
    val size = 29.dp * (24 / span)
    val tint = when (on) { true -> Paint.Energy; false -> Paint.Muted; null -> Paint.Dim }
    // The same line width in all four, whatever each is scaled by.
    Mark(icon.path, tint, size, Modifier.requiredSize(size), stroke = span / 10)
}

@Composable
private fun Line(icon: String, tint: Color, value: String, unit: String, more: @Composable RowScope.() -> Unit = {}) =
    Row(horizontalArrangement = spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Mark(icon, tint, 20.dp)
        Row(horizontalArrangement = spacedBy(6.dp)) {
            Value(value, 21.sp, modifier = Modifier.alignByBaseline())
            UnitText(unit, Modifier.alignByBaseline())
            more()
        }
    }

/** One line. */
@Composable
private fun Pill(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.outlined().padding(horizontal = 6.dp, vertical = 4.dp), spacedBy(8.dp), Alignment.CenterVertically, content)

/** A figure: its colour in the icon alone, the number white and large, the unit quiet beside it. */
@Composable
private fun Reading(icon: DeckIcon, tint: Color, value: String?, unit: String?) = Pill {
    Mark(icon.path, tint, 22.dp)
    Row(horizontalArrangement = spacedBy(5.dp)) {
        Value(value ?: NONE, modifier = Modifier.alignByBaseline())
        unit?.let { UnitText(it, Modifier.alignByBaseline()) }
    }
}

// The system's letters and not the skin's.

@Composable
private fun UnitText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, maxLines = 1, style = TextStyle(Paint.Text, 13.sp, FontWeight.SemiBold, lineHeight = 15.sp))

/** Digits of one width: a changing number does not make its widget shiver. */
@Composable
private fun Value(text: String, size: TextUnit = 23.sp, color: Color = Paint.Text, modifier: Modifier = Modifier) =
    Text(text, modifier, maxLines = 1, style = TextStyle(color, size, FontWeight.Bold, fontFeatureSettings = "tnum"))

@Composable
private fun Media(track: Track?) = Pill {
    val art = track?.art
    if (art != null) Image(art, null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
    else Mark(NOTE, Paint.TextSoft, 20.dp)
    Column(Modifier.widthIn(max = 180.dp)) {
        val title = TextStyle(Paint.Text, 15.sp, FontWeight.SemiBold, lineHeight = 17.sp)
        Text(track?.let { it.title ?: it.source } ?: NONE, style = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        track?.artist?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = TextStyle(Paint.Text, 12.sp, lineHeight = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Where tyres are read in psi; bar elsewhere. */
private val PSI_COUNTRIES = setOf("BR", "US", "GB", "CA")

/** The car from above, each wheel's pressure beside it; a wheel that the car warns about turns red, number and all. */
@Composable
private fun Tyres(kpa: List<Double?>?, alerts: List<Boolean>?, locale: Locale) {
    val inPsi = locale.country in PSI_COUNTRIES
    fun alert(wheel: Int) = alerts?.get(wheel) == true
    fun pressure(wheel: Int) = kpa?.get(wheel).let { if (inPsi) psi(it)?.toString() ?: NONE else oneDecimal(it?.div(100), locale) }
    val side = @Composable { front: Int, align: Alignment.Horizontal ->
        Column(Modifier.width(66.dp).height(92.dp), Arrangement.SpaceBetween, align) {
            listOf(front, front + 2).forEach { wheel ->
                Row(horizontalArrangement = spacedBy(3.dp)) {
                    Value(pressure(wheel), 21.sp, if (alert(wheel)) Paint.Critical else Paint.Text, Modifier.alignByBaseline())
                    UnitText(if (inPsi) "psi" else "bar", Modifier.alignByBaseline())
                }
            }
        }
    }
    Card {
        Row(horizontalArrangement = spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            side(0, Alignment.End)
            CarFromAbove(::alert)
            side(1, Alignment.Start)
        }
    }
}

@Composable
private fun CarFromAbove(alert: (Int) -> Boolean) {
    val glass = remember {
        // The windscreen, then the rear window.
        PathParser().parsePathString(
            "M11 28Q22 22 33 28L30.5 35Q22 32 13.5 35zM13.5 66Q22 69 30.5 66L32 72Q22 76 12 72z",
        ).toPath()
    }
    Canvas(Modifier.size(44.dp, 88.dp)) {
        scale(size.width / 44, pivot = Offset.Zero) {
            listOf(Offset(2f, 14f), Offset(37f, 14f), Offset(2f, 59f), Offset(37f, 59f)).forEachIndexed { wheel, at ->
                drawRoundRect(if (alert(wheel)) Paint.Critical else Paint.TextSoft, at, Size(5f, 16f), CornerRadius(2.5f))
            }
            drawRoundRect(Color(0xFF232C39), Offset(6f, 2f), Size(32f, 84f), CornerRadius(13f))
            drawRoundRect(Color(0x66FFFFFF), Offset(6f, 2f), Size(32f, 84f), CornerRadius(13f), style = Stroke(1.2f))
            drawPath(glass, Color(0x40FFFFFF))
        }
    }
}

/** A brake disc whose rim lights up by thirds. */
@Composable
private fun RegenDial(regen: RegenLevel?) {
    val lit = when (regen) { RegenLevel.LOW -> 1; RegenLevel.MEDIUM -> 2; RegenLevel.HIGH -> 3; null -> 0 }
    val rim = remember { PathParser().parsePathString(REGEN_RIM).toPath() }
    val brake = remember { PathParser().parsePathString(REGEN_BRAKE).toPath().apply { fillType = PathFillType.EvenOdd } }
    Canvas(Modifier.size(38.dp)) {
        scale(size.minDimension / REGEN_BOX, pivot = Offset.Zero) {
            drawPath(brake, if (lit > 0) Paint.Energy else Paint.Dim)
            // The rim is one shape; each third is painted through a wedge cut from the centre.
            val third = REGEN_SWEEP / 3
            for (i in 0 until 3) {
                val wedge = Path().apply {
                    moveTo(REGEN_BOX / 2, REGEN_BOX / 2)
                    val around = Rect(-REGEN_BOX, -REGEN_BOX, 2 * REGEN_BOX, 2 * REGEN_BOX)
                    arcTo(around, REGEN_START + i * third + REGEN_GAP / 2, third - REGEN_GAP, false)
                    close()
                }
                clipPath(wedge) { drawPath(rim, if (i < lit) Paint.Energy else Color(0x33FFFFFF)) }
            }
        }
    }
}

private const val REGEN_BOX = 32f

/** The rim runs clockwise from just below 3 o'clock round to just left of 12 o'clock. */
private const val REGEN_START = 9.6f
private const val REGEN_SWEEP = 250.8f
private const val REGEN_GAP = 7f
private const val REGEN_RIM =
    "M 13.835938 3.1835938 C 7.5579375 4.2335938 3 9.624 3 16 C 3 23.168 8.832 29 16 29 C 22.376 29 27.767406 24.442063 28.816406 " +
        "18.164062 C 28.907406 17.619063 28.539141 17.104672 27.994141 17.013672 C 27.447141 16.922672 26.93575 17.291937 26.84375 " +
        "17.835938 C 25.95475 23.146937 21.395 27 16 27 C 9.935 27 5 22.065 5 16 C 5 10.605 8.8530625 6.04425 14.164062 5.15625 C " +
        "14.709063 5.06525 15.077328 4.5508594 14.986328 4.0058594 C 14.896328 3.4618594 14.378937 3.0955937 13.835938 3.1835938 z"
private const val REGEN_BRAKE =
    "M 17.912109 2.1835938 C 17.472984 2.2054375 17.050234 2.3694531 16.708984 2.6582031 C 16.258984 3.0382031 16 3.5965469 16 " +
        "4.1855469 L 16 8.265625 C 16 9.180625 16.607563 9.9724063 17.476562 10.191406 C 19.608563 10.731406 21.268594 12.390484 " +
        "21.808594 14.521484 C 22.027594 15.391484 22.818375 16 23.734375 16 L 27.814453 16 C 28.404453 16 28.96175 15.740062 " +
        "29.34375 15.289062 C 29.72875 14.833062 29.891016 14.234484 29.791016 13.646484 C 28.799016 7.7964844 24.203516 3.2029375 " +
        "18.353516 2.2109375 C 18.205766 2.1856875 18.058484 2.1763125 17.912109 2.1835938 z M 18.019531 4.1816406 C 23.030531 " +
        "5.0306406 26.968453 8.969 27.814453 14 L 23.748047 14.033203 C 23.027047 11.187203 20.812 8.973625 18 8.265625 L 18 " +
        "4.1855469 L 18.019531 4.1816406 z M 21 6 C 20.448 6 20 6.448 20 7 C 20 7.552 20.448 8 21 8 C 21.552 8 22 7.552 22 7 C 22 " +
        "6.448 21.552 6 21 6 z M 11.181641 7.4765625 C 10.792719 7.5184687 10.454437 7.7856406 10.335938 8.1816406 C 10.175937 " +
        "8.7106406 10.475906 9.2677344 11.003906 9.4277344 L 11.300781 9.5175781 C 9.2627812 10.989578 8 13.365 8 16 C 8 20.411 " +
        "11.589 24 16 24 C 19.569 24 22.649969 21.704156 23.667969 18.285156 C 23.825969 17.756156 23.523141 17.199969 22.994141 " +
        "17.042969 C 22.463141 16.883969 21.908953 17.186844 21.751953 17.714844 C 20.987953 20.277844 18.677 22 16 22 C 12.691 22 10 " +
        "19.309 10 16 C 10 14.07 10.907047 12.332656 12.373047 11.222656 L 12.226562 11.705078 C 12.066563 12.234078 12.366531 " +
        "12.791172 12.894531 12.951172 C 12.991531 12.980172 13.088594 12.994141 13.183594 12.994141 C 13.613594 12.994141 14.010625 " +
        "12.716203 14.140625 12.283203 L 14.957031 9.5742188 C 15.117031 9.0452188 14.817063 8.488125 14.289062 8.328125 L 11.580078 " +
        "7.5136719 C 11.445828 7.4736719 11.311281 7.4625938 11.181641 7.4765625 z M 25 10 C 24.448 10 24 10.448 24 11 C 24 11.552 " +
        "24.448 12 25 12 C 25.552 12 26 11.552 26 11 C 26 10.448 25.552 10 25 10 z M 17.210938 12.003906 C 17.143203 12.012953 " +
        "17.075031 12.042813 17.019531 12.101562 L 13.070312 16.328125 C 12.907313 16.502125 13.03725 16.777344 13.28125 16.777344 L " +
        "15.154297 16.777344 L 14.558594 19.636719 C 14.494594 19.942719 14.897375 20.129578 15.109375 19.892578 L 18.931641 " +
        "15.626953 C 19.088641 15.451953 18.957797 15.179688 18.716797 15.179688 L 16.826172 15.179688 L 17.564453 12.378906 C " +
        "17.625203 12.149406 17.414141 11.976766 17.210938 12.003906 z"

@get:StringRes
internal val ClusterWidget.title
    get() = when (this) {
        ClusterWidget.TRIP -> R.string.trip_now
        ClusterWidget.LAST_50 -> R.string.cluster_last_50
        ClusterWidget.BATTERY_MODE -> R.string.car_battery_mode
        ClusterWidget.REGEN -> R.string.car_regen
        ClusterWidget.ASSIST -> R.string.cluster_assist
        ClusterWidget.TYRES -> R.string.cluster_tyres
        ClusterWidget.AC_TEMP -> R.string.cluster_ac_temp
        ClusterWidget.FAN -> R.string.cluster_fan
        ClusterWidget.WEATHER -> R.string.card_weather
        ClusterWidget.BATTERY -> R.string.car_soc
        ClusterWidget.FUEL -> R.string.car_fuel
        ClusterWidget.RANGE -> R.string.cluster_whole_range
        ClusterWidget.MEDIA -> R.string.cluster_media
    }
