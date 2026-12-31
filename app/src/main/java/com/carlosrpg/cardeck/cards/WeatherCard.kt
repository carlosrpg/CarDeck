package com.carlosrpg.cardeck.cards

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.weather.Day
import com.carlosrpg.cardeck.weather.Forecast
import com.carlosrpg.cardeck.weather.WeatherProblem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** The sky now, and as many of the days ahead as there is room for. */
@Composable
internal fun WeatherCard(actions: CardActions) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val state by actions.weather.collectAsStateWithLifecycle()
    val forecast = state.forecast
    val narrow = maxWidth < 200.dp
    DeckCard(
        Modifier.fillMaxSize(), BuiltinCard.WEATHER, forecast?.let { it.place ?: stringResource(R.string.card_weather) }.takeIf { !narrow },
        // An old one says so.
        forecast?.takeIf { System.currentTimeMillis() - it.at > OLD_MS }?.let {
            val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.at), ZoneId.systemDefault())
            timeText(at, DateFormat.is24HourFormat(LocalContext.current), Locale.getDefault())
        },
        PaddingValues(if (narrow) 12.dp else Space.card),
    ) {
        if (forecast == null) return@DeckCard NoWeather(actions, state.problem)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val high = maxHeight
            val wide = maxWidth
            when {
                wide >= 560.dp && high < 200.dp -> Row(Modifier.fillMaxSize(), spacedBy(18.dp), Alignment.CenterVertically) {
                    SkyArt(forecast.sky, forecast.isDay, high)
                    Now(forecast, 64, Modifier.width(150.dp))
                    Days(forecast, 6, high, Modifier.weight(1f))
                }
                narrow -> Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                    SkyArt(forecast.sky, forecast.isDay, minOf(wide * .62f, high * .42f))
                    Numeral("${forecast.tempC}°", 50)
                    val line = Modifier.fillMaxWidth()
                    FittedWords(stringResource(forecast.sky.label), line, bold = true, align = TextAlign.Center)
                    forecast.today()?.let { FittedWords(range(it), line, 16, color = DeckTheme.colors.muted, align = TextAlign.Center) }
                }
                // The sky's name needs the whole width.
                wide < 300.dp -> Column(Modifier.fillMaxSize(), spacedBy(6.dp)) {
                    val strip = (high * .44f).coerceIn(74.dp, 104.dp)
                    val top = high - strip - 37.dp
                    Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Numeral("${forecast.tempC}°", (top.value / 1.05f).toInt().coerceIn(28, 72))
                        SkyArt(forecast.sky, forecast.isDay, top.coerceIn(28.dp, 96.dp))
                    }
                    FittedWords(stringResource(forecast.sky.label), Modifier.fillMaxWidth(), 20, bold = true)
                    Days(forecast, (wide / 70.dp).toInt(), strip, Modifier.fillMaxWidth())
                }
                else -> Column(Modifier.fillMaxSize(), spacedBy(10.dp)) {
                    val strip = minOf(high * .44f, 104.dp)
                    val art = minOf(high - strip - 10.dp, wide * .4f)
                    Row(Modifier.weight(1f).fillMaxWidth(), spacedBy(10.dp), Alignment.CenterVertically) {
                        val size = minOf(84f, (high - strip).value * .56f).toInt()
                        Now(forecast, size, Modifier.weight(1f))
                        SkyArt(forecast.sky, forecast.isDay, art)
                    }
                    Days(forecast, (wide / 70.dp).toInt().coerceAtMost(7), strip, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private const val OLD_MS = 45 * 60_000L

/** The first day may be missing from a forecast of yesterday evening. */
internal fun Forecast.today() = days.firstOrNull { it.date == LocalDate.now() }

internal fun range(day: Day) = "${day.maxC}° / ${day.minC}°"

@Composable
private fun Now(forecast: Forecast, size: Int, modifier: Modifier) = Column(modifier) {
    Numeral("${forecast.tempC}°", size)
    FittedWords(stringResource(forecast.sky.label), Modifier.fillMaxWidth(), 20, 2, bold = true)
}

@Composable
private fun Days(forecast: Forecast, count: Int, high: Dp, modifier: Modifier) = Row(modifier, spacedBy(10.dp)) {
    val today = LocalDate.now()
    val locale = Locale.getDefault()
    val name = stringResource(R.string.weather_today)
    val days = forecast.days.take(count)
    val names = days.map {
        if (it.date == today) name else dateText(it.date.atStartOfDay(), "EEE", locale)
    }
    val temps = days.map { "${it.maxC}° ${it.minC}°" }
    days.forEachIndexed { i, day ->
        Column(Modifier.weight(1f), spacedBy(4.dp), Alignment.CenterHorizontally) {
            val line = Modifier.fillMaxWidth()
            val color = if (i == 0) DeckTheme.colors.text else DeckTheme.colors.muted
            FittedWords(names[i], line, 16, bold = i == 0, color = color, align = TextAlign.Center, alike = names)
            SkyArt(day.sky, true, (high - 52.dp).coerceIn(28.dp, 60.dp), label = stringResource(day.sky.label))
            FittedWords(temps[i], line, 16, bold = true, align = TextAlign.Center, alike = temps)
        }
    }
}

@Composable
private fun NoWeather(actions: CardActions, problem: WeatherProblem?) {
    val again = Way(DeckIcon.REGEN, stringResource(R.string.try_again), actions::retryWeather)
    val (text, way) = when (problem) {
        null -> R.string.weather_loading to null
        WeatherProblem.NO_PERMISSION ->
            R.string.weather_no_permission to Way(DeckIcon.SETTINGS, stringResource(R.string.how_to_allow), actions::showPermissions)
        WeatherProblem.NO_LOCATION -> R.string.weather_no_location to again
        WeatherProblem.OFFLINE -> R.string.weather_offline to again
    }
    Notice(DeckIcon.PARTLY_CLOUDY, stringResource(text), actions, *listOfNotNull(way).toTypedArray())
}
