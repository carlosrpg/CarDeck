package com.carlosrpg.cardeck.trip

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A trip that was driven, or is being driven. Null: not known. The two rates come with it, not from the totals: what the engine
 * charged and what it drove are for the recorder to tell apart. [speeds]: km/h at even distances, for its line.
 */
data class Trip(
    val id: String, val startMs: Long, val endMs: Long, val km: Double, val drivingMs: Long, val from: String? = null,
    val to: String? = null, val kwh: Double? = null, val litres: Double? = null, val kwhPer100: Double? = null, val kmPerL: Double? = null,
    val electricKm: Double? = null, val maxKmh: Int? = null, val cost: Double? = null, val speeds: List<Float> = emptyList(),
) {
    val averageKmh get() = averageKmh(km, drivingMs)
    fun day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
}

/** [ready] false: this version does not record trips yet. [trips]: those that have ended. */
data class TripsState(val ready: Boolean = false, val current: Trip? = null, val trips: List<Trip> = emptyList()) {
    /** The newest first, the one under way before all. */
    val newest by lazy { listOfNotNull(current) + trips.sortedByDescending { it.startMs } }
}

/** The time the car stood still does not count, and under a minute says nothing. */
fun averageKmh(km: Double, drivingMs: Long) = if (drivingMs < 60_000) null else (km / (drivingMs / 3_600_000.0)).toInt()

enum class Period { DAY, WEEK, MONTH, ALL }

/** The trips of the day, the week or the month that [today] is in. */
fun List<Trip>.of(period: Period, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId): List<Trip> {
    val from = when (period) {
        Period.DAY -> today
        Period.WEEK -> today.with(TemporalAdjusters.previousOrSame(weekStart))
        Period.MONTH -> today.withDayOfMonth(1)
        Period.ALL -> return this
    }
    return filter { it.day(zone) >= from }
}

/** [whole] false: some of the trips do not say, so it is at least this. */
data class Sum(val value: Double, val whole: Boolean)

/** Null when no trip says. */
fun List<Trip>.sum(of: (Trip) -> Double?): Sum? {
    val known = mapNotNull(of)
    return if (known.isEmpty()) null else Sum(known.sum(), known.size == size)
}

/** What the interface reads and asks of the trips. **Nothing records them yet**, so outside the simulation there is none to clear. */
class Trips(first: TripsState = TripsState()) {
    private val _state = MutableStateFlow(first)
    val state: StateFlow<TripsState> = _state.asStateFlow()

    /** The deck's own list, and not the trip under way. **Never the car's Trip B**: it is the driver's, and is only read. */
    fun clear() = _state.update { it.copy(trips = emptyList()) }
}
