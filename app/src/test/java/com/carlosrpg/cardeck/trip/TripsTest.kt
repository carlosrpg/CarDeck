package com.carlosrpg.cardeck.trip

import com.google.common.truth.Truth.assertThat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.jupiter.api.Test

class TripsTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun trip(day: LocalDate, hour: Int = 12, km: Double = 10.0, cost: Double? = null): Trip {
        val start = LocalDateTime.of(day.year, day.month, day.dayOfMonth, hour, 0).atZone(zone).toInstant().toEpochMilli()
        return Trip("$day $hour", start, start + 60_000, km, 60_000, cost = cost)
    }

    @Test
    fun `a day, a week and a month begin at local midnight, the week on the country's own day`() {
        // A Sunday.
        val today = LocalDate.of(2026, 3, 1)
        val late = trip(LocalDate.of(2026, 2, 28), 23)
        val now = trip(today, 0)
        val monday = trip(LocalDate.of(2026, 2, 23))
        val all = listOf(late, now, monday)
        assertThat(all.of(Period.DAY, today, DayOfWeek.SUNDAY, zone)).containsExactly(now)
        assertThat(all.of(Period.WEEK, today, DayOfWeek.SUNDAY, zone)).containsExactly(now)
        assertThat(all.of(Period.WEEK, today, DayOfWeek.MONDAY, zone)).containsExactly(late, now, monday)
        assertThat(all.of(Period.MONTH, today, DayOfWeek.MONDAY, zone)).containsExactly(now)
        assertThat(all.of(Period.ALL, today, DayOfWeek.MONDAY, zone)).isEqualTo(all)
    }

    @Test
    fun `a total says when some of the trips do not know, and there is none when no trip does`() {
        val day = LocalDate.of(2026, 3, 1)
        val all = listOf(trip(day, 1, cost = 2.0), trip(day, 2, cost = 3.0))
        assertThat(all.sum { it.cost }).isEqualTo(Sum(5.0, whole = true))
        assertThat((all + trip(day, 3)).sum { it.cost }).isEqualTo(Sum(5.0, whole = false))
        assertThat(listOf(trip(day)).sum { it.cost }).isNull()
    }

    @Test
    fun `the average is over the time that the car moved, and under a minute there is none`() {
        assertThat(averageKmh(30.0, 1_800_000)).isEqualTo(60)
        assertThat(averageKmh(.2, 30_000)).isNull()
    }

    @Test
    fun `a small cost shows its cents`() {
        assertThat(money(.85)).containsMatch("0[.,]85$")
        assertThat(money(123.4)).endsWith("123")
    }

    @Test
    fun `clearing keeps the trip under way`() {
        val now = trip(LocalDate.of(2026, 3, 1))
        val trips = Trips(TripsState(true, now, listOf(trip(LocalDate.of(2026, 2, 1)))))
        trips.clear()
        assertThat(trips.state.value.newest).containsExactly(now)
    }
}
