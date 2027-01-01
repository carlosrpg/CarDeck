package com.carlosrpg.cardeck.trip

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.SpeedLine
import com.carlosrpg.cardeck.cards.dateText
import com.carlosrpg.cardeck.cards.now
import com.carlosrpg.cardeck.cards.oneDecimal
import com.carlosrpg.cardeck.cards.orNone
import com.carlosrpg.cardeck.cards.spanText
import com.carlosrpg.cardeck.cards.timeText
import com.carlosrpg.cardeck.editor.Sure
import com.carlosrpg.cardeck.settings.SettingsTab
import com.carlosrpg.cardeck.shell.Ask
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.ListRow
import com.carlosrpg.cardeck.theme.NONE
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/** Kept while the deck runs. */
private var period by mutableStateOf(Period.WEEK)

private val PERIODS = listOf(R.string.weather_today, R.string.trips_week, R.string.trips_month, R.string.trips_all)

/** The totals of a day, a week or a month over its trips, and what the car itself counts; or the one trip whose id is [open]. */
@Composable
internal fun TripsPage(actions: CardActions, open: String?, ask: Ask?, send: (DeckEvent) -> Unit) {
    val state by actions.trips.state.collectAsStateWithLifecycle()
    state.newest.find { it.id == open }?.let { return Detail(actions, it, it === state.current, ask, send) }
    // It is gone: or the first Back would do nothing that can be seen.
    if (open != null) LaunchedEffect(open) { actions.showTrips() }
    val zone = ZoneId.systemDefault()
    val today = now().toLocalDate()
    Box(Modifier.fillMaxSize()) {
        SheetFrame(stringResource(R.string.trips_title), Modifier.fillMaxSize(), actions::goBack, action = {
            if (state.trips.isNotEmpty()) BigButton(stringResource(R.string.trips_clear)) { send(DeckEvent.Question(Ask.ClearTrips)) }
        }) {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = spacedBy(Space.gap)) {
                if (state.newest.isEmpty()) {
                    if (state.ready) item {
                        Words(stringResource(R.string.trips_none), Modifier.padding(vertical = 8.dp), 20, color = DeckTheme.colors.muted)
                    }
                } else {
                    val shown = state.newest.of(period, today, WeekFields.of(Locale.getDefault()).firstDayOfWeek, zone)
                    item { Segments(PERIODS.map { stringResource(it) }, period.ordinal) { period = Period.entries[it] } }
                    item { Totals(shown) }
                    if (shown.isEmpty()) item {
                        Words(stringResource(R.string.trips_none_then), size = 20, color = DeckTheme.colors.muted)
                    }
                    shown.groupBy { it.day(zone) }.forEach { (day, trips) ->
                        item(day.toString()) {
                            Words(dayText(day, today), Modifier.padding(top = 6.dp), 20, bold = true, color = DeckTheme.colors.muted)
                        }
                        items(trips, { it.id }) { trip -> Line(trip, trip === state.current) { actions.showTrips(trip.id) } }
                    }
                }
                item { FromTheCar(actions) }
            }
        }
        if (ask == Ask.ClearTrips) Sure(
            stringResource(R.string.trips_clear_title), stringResource(R.string.trips_clear_text), R.string.trips_clear,
            { send(DeckEvent.Question(null)) },
        ) {
            actions.trips.clear()
            send(DeckEvent.Question(null))
        }
    }
}

@Composable
private fun dayText(day: LocalDate, today: LocalDate) = when (day) {
    today -> stringResource(R.string.weather_today)
    today.minusDays(1) -> stringResource(R.string.yesterday)
    else -> dateText(day.atStartOfDay(), "EEEE, d MMM", Locale.getDefault())
}

@Composable
private fun Trip.way() =
    if (from != null || to != null) "${from ?: NONE} → ${to ?: "…"}" else stringResource(R.string.trip_nowhere)

/** 08:12 – 08:50. */
@Composable
private fun Trip.hours(now: Boolean): String {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val locale = Locale.getDefault()
    fun text(at: Long) = timeText(LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()), is24, locale)
    return "${text(startMs)} – ${if (now) stringResource(R.string.trip_under_way) else text(endMs)}"
}

@Composable
private fun Line(trip: Trip, now: Boolean, onClick: () -> Unit) = ListRow(
    trip.way(), Modifier.height(80.dp), "${trip.hours(now)} · ${spanText(trip.endMs - trip.startMs)}", true.takeIf { now },
    trailing = { Numeral(oneDecimal(trip.km, Locale.getDefault()), 30, unit = "km") }, onClick = onClick,
)

/** [value] with its [unit] under its name, for a grid of them. */
private class Fact(val name: Int, val value: String, val unit: String? = null)

private fun decimal(name: Int, value: Double?, unit: String) =
    Fact(name, oneDecimal(value, Locale.getDefault()), unit.takeIf { value != null })

private fun Sum?.fact(name: Int, unit: String) =
    decimal(name, this?.value, unit).let { if (this?.whole == false) Fact(name, "≥ ${it.value}", unit) else it }

/** Less than nothing was used when the engine left the battery fuller. With trips that do not say, nobody knows whether it did. */
private fun energy(used: Sum?): Fact {
    val back = used != null && used.value < 0
    val known = used?.takeIf { !back || it.whole }
    return known?.copy(value = abs(known.value)).fact(if (back) R.string.trips_recovered else R.string.trip_energy, "kWh")
}

/**
 * From R$ 10 on without the cents: at a glance they say nothing.
 * shortcut: always in reais, whatever the language; the price settings should bring the currency when somebody pays in another.
 */
internal fun money(value: Double) = NumberFormat.getCurrencyInstance().apply {
    currency = Currency.getInstance("BRL")
    maximumFractionDigits = if (value < 10) 2 else 0
}.format(value)

@Composable
private fun Totals(trips: List<Trip>) {
    val km = trips.sumOf { it.km }
    val driving = trips.sumOf { it.drivingMs }
    val cost = trips.sum { it.cost }
    Facts(
        listOf(
            decimal(R.string.trip_distance, km, "km"), Fact(R.string.trip_time, spanText(trips.sumOf { it.endMs - it.startMs })),
            Fact(R.string.trip_average, averageKmh(km, driving).orNone(), "km/h"),
            energy(trips.sum { it.kwh }), trips.sum { it.litres }.fact(R.string.trip_fuel, "L"),
            Fact(R.string.trip_cost, cost?.let { (if (it.whole) "" else "≥ ") + money(it.value) }.orNone()),
        ),
    )
}

/** Three in a line, or as many as the width has room for. */
@Composable
private fun Facts(facts: List<Fact>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val across = minOf(facts.size, if (maxWidth >= 900.dp) 6 else if (maxWidth >= 480.dp) 3 else 2)
    val names = facts.map { stringResource(it.name) }
    // One size for all the numbers.
    val longest = facts.maxOf { it.value.length + if (it.unit == null) 0 else it.unit.length / 2 + 1 }
    val size = minOf(38f, (maxWidth.value / across - 48) / (longest * .58f)).toInt().coerceAtLeast(20)
    Column(verticalArrangement = spacedBy(8.dp)) {
        facts.chunked(across).forEach { row ->
            Row(horizontalArrangement = spacedBy(8.dp)) {
                row.forEach { fact ->
                    Column(
                        Modifier.weight(1f).background(DeckTheme.colors.button, DeckTheme.style.tile)
                            .semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 12.dp),
                        spacedBy(4.dp),
                    ) {
                        FittedWords(
                            stringResource(fact.name), Modifier.fillMaxWidth(), color = DeckTheme.colors.muted, alike = names,
                        )
                        Numeral(fact.value, size, Modifier.height((size * 1.1f).dp), unit = fact.unit, unitSize = 16)
                    }
                }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** True in every build. Trip B is the driver's own: it is read, and nothing here clears it. */
@Composable
private fun FromTheCar(actions: CardActions) = Column(verticalArrangement = spacedBy(Space.gap)) {
    val car = actions.car.shown(CarGroup.TRIP)
    Words(stringResource(R.string.trips_from_car), Modifier.padding(top = 10.dp), 20, bold = true, color = DeckTheme.colors.muted)
    Facts(
        listOf(
            decimal(R.string.trip_since_start, car.runKm, "km"), decimal(R.string.car_trip_b, car.tripBKm, "km"),
            Fact(R.string.car_odometer, car.odometerKm?.toInt().orNone(), "km".takeIf { car.odometerKm != null }),
        ),
    )
    Facts(
        listOf(
            decimal(R.string.trip_b_energy, car.tripBKwh, "kWh/100 km"), decimal(R.string.trip_b_fuel, car.tripBFuel, "L/100 km"),
        ),
    )
}

@Composable
private fun Detail(actions: CardActions, trip: Trip, now: Boolean, ask: Ask?, send: (DeckEvent) -> Unit) = Box(Modifier.fillMaxSize()) {
    DetailSheet(actions, trip, now, { send(DeckEvent.Open(Page.SETTINGS, SettingsTab.CAR.name)) }) {
        send(DeckEvent.Question(Ask.DeleteTrip(trip.id)))
    }
    if (ask == Ask.DeleteTrip(trip.id)) Sure(
        stringResource(R.string.trips_delete_title), stringResource(R.string.trips_delete_text), R.string.trips_delete,
        { send(DeckEvent.Question(null)) },
    ) {
        actions.trips.delete(trip.id)
        // The list; the question goes with the page of the trip.
        actions.showTrips()
    }
}

@Composable
private fun DetailSheet(actions: CardActions, trip: Trip, now: Boolean, onPrices: () -> Unit, onDelete: () -> Unit) = SheetFrame(
    trip.way(), Modifier.fillMaxSize(), { actions.showTrips() }, stringResource(R.string.trips_back),
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), spacedBy(Space.gap)) {
        val day = dayText(trip.day(ZoneId.systemDefault()), now().toLocalDate())
        Words("$day, ${trip.hours(now)}", size = 20, color = DeckTheme.colors.muted)
        val route by produceState<List<RoutePoint>?>(null, trip) { value = actions.trips.route(trip.id) }
        route?.let {
            if (it.size > 1) TripMap(it, Modifier.fillMaxWidth().height(360.dp))
            else Words(stringResource(R.string.trip_no_map), color = DeckTheme.colors.muted)
        }
        Shares(trip)
        SpeedLine(trip.speeds, Modifier.fillMaxWidth().height(150.dp))
        if (trip.speeds.size > 1) Words(stringResource(R.string.trip_line), size = TextSize.SMALL, color = DeckTheme.colors.muted)
        Facts(
            listOf(
                decimal(R.string.trip_distance, trip.km, "km"), Fact(R.string.trip_time, spanText(trip.endMs - trip.startMs)),
                Fact(R.string.trip_average, trip.averageKmh.orNone(), "km/h"),
                energy(trip.kwh?.let { Sum(it, true) }), decimal(R.string.trip_energy_rate, trip.kwhPer100, "kWh/100"),
                decimal(R.string.trip_electric, trip.electricKm, "km"),
                decimal(R.string.trip_fuel, trip.litres, "L"), decimal(R.string.trip_fuel_rate, trip.kmPerL, "km/L"),
                Fact(R.string.trip_max, trip.maxKmh.orNone(), "km/h"),
                Fact(R.string.trip_cost, trip.cost?.let(::money).orNone()),
            ),
        )
        // What was used is known, so only a price can have been missing.
        if (!now && trip.cost == null && trip.litres != null && trip.kwh != null) {
            Words(stringResource(R.string.trips_no_price), color = DeckTheme.colors.muted)
            BigButton(stringResource(R.string.trips_enter_prices), Modifier.fillMaxWidth(), onClick = onPrices)
        }
        // Not beside the title, which can be two long names. The one under way is not in the list yet.
        if (!now) BigButton(stringResource(R.string.trips_delete), Modifier.fillMaxWidth(), onClick = onDelete)
    }
}
