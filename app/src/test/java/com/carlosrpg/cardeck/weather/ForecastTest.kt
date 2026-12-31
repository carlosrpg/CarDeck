package com.carlosrpg.cardeck.weather

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.json.JSONException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ForecastTest {
    private val answer = """{"current":{"time":"2026-05-01T14:00","temperature_2m":22.6,"weather_code":2,"is_day":1},
        "daily":{"time":["2026-05-01","2026-05-02","2026-05-03"],"weather_code":[2,61,null],
        "temperature_2m_max":[27.4,24.5,22.0],"temperature_2m_min":[-0.4,15.6,14.0]}}"""
    private val first = LocalDate.of(2026, 5, 1)
    private val forecast = parseForecast(answer, 1_000, "São Paulo")

    @Test
    fun `an answer is read, without the days that miss a value`() {
        assertThat(forecast).isEqualTo(
            Forecast(
                23, Sky.PARTLY_CLOUDY, true, listOf(Day(first, Sky.PARTLY_CLOUDY, 27, 0), Day(first.plusDays(1), Sky.RAIN, 25, 16)),
                1_000, "São Paulo",
            ),
        )
        assertThrows<JSONException> { parseForecast("<html>", 0, null) }
        assertThrows<JSONException> { parseForecast("""{"error":true}""", 0, null) }
    }

    @Test
    fun `an old one is worth nothing, and past days go`() {
        val hour = 3_600_000L
        assertThat(forecast.usable(1_000 + 5 * hour, first)).isEqualTo(forecast)
        assertThat(forecast.usable(1_000 + 7 * hour, first)).isNull()
        // The clock was set back.
        assertThat(forecast.usable(0, first)).isNull()
        assertThat(forecast.usable(1_000 + hour, first.plusDays(1))?.days?.map { it.date }).containsExactly(first.plusDays(1))
    }

    @Test
    fun `every code has a sky`() {
        val skies = mapOf(
            0 to Sky.CLEAR, 1 to Sky.CLEAR, 2 to Sky.PARTLY_CLOUDY, 3 to Sky.CLOUDY, 45 to Sky.FOG, 55 to Sky.DRIZZLE, 65 to Sky.RAIN,
            81 to Sky.RAIN, 75 to Sky.SNOW, 86 to Sky.SNOW, 95 to Sky.THUNDER, 99 to Sky.THUNDER, 1234 to Sky.CLOUDY,
        )
        assertThat(skies.keys.associateWith(Sky::of)).isEqualTo(skies)
    }

    @Test
    fun `it asks again soon, then every five minutes`() {
        assertThat((0..6).map(::retryMs)).containsExactly(15_000L, 30_000L, 60_000L, 120_000L, 240_000L, 300_000L, 300_000L).inOrder()
    }

    @Test
    fun `the wait for the permission does not count as failures`() {
        val waiting = (1..100).fold(0) { n, _ -> failures(n, WeatherProblem.NO_PERMISSION) }
        val first = failures(waiting, WeatherProblem.NO_LOCATION)
        assertThat(retryMs(first - 1)).isEqualTo(15_000)
        assertThat(retryMs(failures(first, WeatherProblem.OFFLINE) - 1)).isEqualTo(30_000)
        assertThat(failures(5, null)).isEqualTo(0)
    }

    @Test
    fun `the position that leaves the car is rounded`() {
        assertThat(rounded(-23.56137)).isEqualTo(-23.56)
        assertThat(rounded(-46.6)).isEqualTo(-46.6)
    }
}
