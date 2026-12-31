package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press
import com.carlosrpg.cardeck.trip.Period
import com.carlosrpg.cardeck.trip.of
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

/** The trip under way, or the last one; until the list has been read, what the car itself counts. A tap opens the page. */
@Composable
internal fun TripsCard(actions: CardActions) {
    val state by actions.trips.state.collectAsStateWithLifecycle()
    val open = stringResource(R.string.trips_open)
    val card = Modifier.fillMaxSize().semantics { onClick(open, null) }
        .press(DeckTheme.style.card, Color.Transparent) { actions.showTrips() }
    val trip = state.newest.firstOrNull()
    val locale = Locale.getDefault()
    if (trip == null && state.ready) return DeckCard(card, BuiltinCard.TRIPS, stringResource(R.string.card_trips)) {
        Notice(DeckIcon.TRIP, stringResource(R.string.trips_none), actions)
    }
    if (trip == null) return DeckCard(card, BuiltinCard.TRIPS, stringResource(R.string.trip_since_start)) {
        val car = actions.car.shown(CarGroup.TRIP)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val size = minOf(maxHeight.value * .4f, maxWidth.value * .24f, 72f).toInt()
            Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
                Numeral(oneDecimal(car.runKm, locale), size, unit = "km")
                Column {
                    Words(stringResource(R.string.car_trip_b), color = DeckTheme.colors.muted, maxLines = 1)
                    Numeral(oneDecimal(car.tripBKm, locale), (size * .62f).toInt(), unit = "km")
                }
            }
        }
    }
    val now = trip === state.current
    DeckCard(
        card, BuiltinCard.TRIPS, stringResource(if (now) R.string.trip_now else R.string.trip_last),
        if (now) spanText(trip.endMs - trip.startMs) else whenText(trip.endMs),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val size = minOf(maxHeight.value * .3f, 64f).toInt()
            val wide = maxWidth >= 300.dp
            Column(Modifier.fillMaxSize(), spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Numeral(oneDecimal(trip.km, locale), size, unit = "km", unitSize = 22)
                    if (wide) Column(horizontalAlignment = Alignment.End) {
                        val zone = ZoneId.systemDefault()
                        val today = state.newest.of(Period.DAY, now().toLocalDate(), WeekFields.of(locale).firstDayOfWeek, zone)
                        Words(stringResource(R.string.weather_today), size = 16, color = DeckTheme.colors.muted, maxLines = 1)
                        Words("${oneDecimal(today.sumOf { it.km }, locale)} km", bold = true, maxLines = 1)
                    }
                }
                SpeedLine(trip.speeds, Modifier.weight(1f).fillMaxWidth())
                val use = listOfNotNull(
                    trip.kwhPer100?.let { "${oneDecimal(it, locale)} kWh/100" }, trip.kmPerL?.let { "${oneDecimal(it, locale)} km/L" },
                )
                Row(Modifier.fillMaxWidth(), spacedBy(12.dp)) {
                    use.forEachIndexed { i, text ->
                        FittedWords(
                            text, Modifier.weight(1f), bold = true, alike = use,
                            align = if (i == 0) TextAlign.Start else TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}

/** The speed over the way, from its first point to its last. Straight when there is nothing to draw it from. */
@Composable
internal fun SpeedLine(speeds: List<Float>, modifier: Modifier) {
    val colors = DeckTheme.colors
    Spacer(modifier.drawBehind {
        val dot = minOf(7.dp.toPx(), size.height / 4)
        val top = speeds.maxOrNull()?.takeIf { it > 0 }
        val points = if (top == null || speeds.size < 2) listOf(.5f, .5f) else speeds.map { 1 - it / top }
        val at = points.mapIndexed { i, y ->
            Offset(dot + (size.width - 2 * dot) * i / (points.size - 1), dot + (size.height - 2 * dot) * y)
        }
        val line = Path().apply {
            moveTo(at[0].x, at[0].y)
            at.zipWithNext { a, b ->
                val middle = (a.x + b.x) / 2
                cubicTo(middle, a.y, middle, b.y, b.x, b.y)
            }
        }
        val under = Path().apply {
            addPath(line)
            lineTo(at.last().x, size.height)
            lineTo(at[0].x, size.height)
            close()
        }
        if (top != null) drawPath(under, colors.track)
        drawPath(line, colors.accent, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(colors.text, dot, at[0])
        drawCircle(colors.accent, dot, at.last())
    })
}
