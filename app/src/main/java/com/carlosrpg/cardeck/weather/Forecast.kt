package com.carlosrpg.cardeck.weather

import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import java.time.LocalDate
import kotlin.math.roundToInt
import org.json.JSONObject

enum class Sky(@param:StringRes val label: Int) {
    CLEAR(R.string.sky_clear), PARTLY_CLOUDY(R.string.sky_partly_cloudy), CLOUDY(R.string.sky_cloudy), FOG(R.string.sky_fog),
    DRIZZLE(R.string.sky_drizzle), RAIN(R.string.sky_rain), SNOW(R.string.sky_snow), THUNDER(R.string.sky_thunder);

    companion object {
        /** By the WMO's code for the weather. */
        fun of(code: Int): Sky = when (code) {
            0, 1 -> CLEAR
            2 -> PARTLY_CLOUDY
            45, 48 -> FOG
            in 51..57 -> DRIZZLE
            in 61..67, in 80..82 -> RAIN
            in 71..77, 85, 86 -> SNOW
            in 95..99 -> THUNDER
            else -> CLOUDY
        }
    }
}

data class Day(val date: LocalDate, val sky: Sky, val maxC: Int, val minC: Int)

/** [at]: when it was fetched, by the clock of the wall. */
data class Forecast(val tempC: Int, val sky: Sky, val isDay: Boolean, val days: List<Day>, val at: Long, val place: String? = null)

enum class WeatherProblem { NO_PERMISSION, NO_LOCATION, OFFLINE }

/** The last forecast stays while a new one cannot be had, for as long as it is worth something ([usable]). */
data class WeatherState(
    val forecast: Forecast? = null, val problem: WeatherProblem? = null,
    /** When the last try ended, so that a second failure of the same kind can be told; 0: none yet. */
    val triedAt: Long = 0,
)

/** An answer of Open-Meteo. A day with a missing value is left out. */
internal fun parseForecast(json: String, at: Long, place: String?): Forecast {
    val root = JSONObject(json)
    val now = root.getJSONObject("current")
    val daily = root.getJSONObject("daily")
    val dates = daily.getJSONArray("time")
    val codes = daily.getJSONArray("weather_code")
    val max = daily.getJSONArray("temperature_2m_max")
    val min = daily.getJSONArray("temperature_2m_min")
    val days = (0 until dates.length()).filter { i -> listOf(codes, max, min).none { it.isNull(i) } }.map { i ->
        Day(LocalDate.parse(dates.getString(i)), Sky.of(codes.getInt(i)), max.getDouble(i).roundToInt(), min.getDouble(i).roundToInt())
    }
    val temperature = now.getDouble("temperature_2m").roundToInt()
    return Forecast(temperature, Sky.of(now.getInt("weather_code")), now.getInt("is_day") == 1, days, at, place)
}

/** What is still true of it [now]: no day that has passed, and nothing at all of a morning's forecast in the evening. */
internal fun Forecast.usable(now: Long, today: LocalDate): Forecast? =
    if (now - at !in 0..USABLE_MS) null else copy(days = days.filter { it.date >= today })

private const val USABLE_MS = 6 * 3_600_000L

/** How often it has failed in a row. Without the permission nothing was asked: the first try after the grant is a first one. */
internal fun failures(before: Int, problem: WeatherProblem?) = when (problem) {
    null, WeatherProblem.NO_PERMISSION -> 0
    else -> before + 1
}

/** 15 s, 30 s, 1 min, 2 min, 4 min, then every 5 min. */
internal fun retryMs(tries: Int): Long = minOf(15_000L shl tries.coerceAtMost(5), 300_000L)

/** About a kilometre: all that a forecast needs, and all that leaves the car. */
internal fun rounded(degrees: Double) = (degrees * 100).roundToInt() / 100.0
