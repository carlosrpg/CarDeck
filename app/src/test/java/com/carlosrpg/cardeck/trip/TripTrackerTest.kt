package com.carlosrpg.cardeck.trip

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import org.json.JSONObject
import org.junit.jupiter.api.Test

class TripTrackerTest {
    private val tracker = TripTracker()
    private val ended = mutableListOf<Trip>()

    private fun read(r: TripReading) = tracker.read(r)?.let { ended += it }
    private fun off(at: Long) = read(TripReading(at, ignitionOn = false, speedKmh = 0))

    /**
     * Two seconds between looks, from minute [from] to minute [to], at 60 km/h: a km a minute. The rest is by the km of this drive.
     * [run]: what the counter of the ignition cycle showed at its beginning.
     */
    private fun drive(from: Int, to: Int, run: Double? = 0.0, more: TripReading.(Double) -> TripReading = { this }) {
        for (i in 0..(to - from) * 30) {
            val km = i / 30.0
            read(TripReading(from * MINUTE + i * 2_000L, true, 60, runKm = run?.plus(km)).more(km))
        }
    }

    private fun kill() {
        val open = tracker.open!!
        val copy = OpenTrip.fromJson(JSONObject(open.toJson().toString()))
        assertThat(copy.toJson().toString()).isEqualTo(open.toJson().toString())
        tracker.open = copy
    }

    private fun live() = tracker.open!!.let { it.toTrip(it.lastMs) }

    @Test
    fun `a trip ends where the car was parked, once that is ten minutes ago`() {
        drive(5, 35)
        off(36 * MINUTE)
        off(45 * MINUTE)
        assertThat(ended).isEmpty()
        off(46 * MINUTE)
        val trip = ended.single()
        assertThat(trip.startMs).isEqualTo(5 * MINUTE)
        assertThat(trip.endMs).isEqualTo(36 * MINUTE)
        assertThat(trip.km).isWithin(.01).of(30.0)
        assertThat(trip.drivingMs).isEqualTo(30 * MINUTE)
        assertThat(trip.averageKmh).isAnyOf(59, 60)
        assertThat(trip.maxKmh).isEqualTo(60)
        assertThat(tracker.open).isNull()
    }

    @Test
    fun `a pause goes on with the trip, and the counter that starts again is added`() {
        drive(0, 10)
        off(11 * MINUTE)
        off(18 * MINUTE)
        drive(19, 24)
        off(25 * MINUTE)
        off(36 * MINUTE)
        val trip = ended.single()
        assertThat(trip.km).isWithin(.05).of(15.0)
        assertThat(trip.drivingMs).isEqualTo(15 * MINUTE)
        assertThat(trip.endMs).isEqualTo(25 * MINUTE)
    }

    @Test
    fun `a car that was only switched on, or put in its place, is no trip`() {
        for (i in 0..300L) read(TripReading(i * 2_000, true, 0, runKm = 0.0))
        assertThat(tracker.open!!.hasMoved).isFalse()
        read(TripReading(602_000, true, 4, runKm = 0.0))
        off(604_000)
        off(604_000 + TripTracker.END_MS)
        assertThat(tracker.open).isNull()
        assertThat(ended).isEmpty()
    }

    @Test
    fun `a head unit that was off ends the trip at the last look, and a new one begins`() {
        drive(0, 10)
        read(TripReading(600 * MINUTE, true, 0, runKm = 0.0))
        assertThat(ended.single().endMs).isEqualTo(10 * MINUTE)
        assertThat(tracker.open!!.startMs).isEqualTo(600 * MINUTE)
    }

    @Test
    fun `no answer of the car for long ends it too, and a clock put back ends it where it was`() {
        drive(0, 10)
        assertThat(tracker.end(19 * MINUTE)).isNull()
        assertThat(tracker.end(20 * MINUTE)!!.km).isWithin(.01).of(10.0)
        drive(100, 110)
        read(TripReading(50 * MINUTE, true, 0))
        assertThat(ended.single().endMs).isEqualTo(110 * MINUTE)
    }

    @Test
    fun `a car that moves is driven, whatever the ignition says`() {
        read(TripReading(0, false, 0, odometerKm = 100.0))
        assertThat(tracker.open).isNull()
        read(TripReading(10_000, false, 0, odometerKm = 101.0))
        assertThat(tracker.open).isNotNull()
        val other = TripTracker()
        other.read(TripReading(0, false, 30))
        assertThat(other.open).isNotNull()
    }

    @Test
    fun `what the cycle counted while the head unit started belongs to the trip`() {
        for (km in listOf(.6, .7, .9, 1.0)) {
            tracker.open = null
            drive(0, 10, run = km)
            assertThat(live().km).isWithin(.01).of(10 + km)
        }
    }

    @Test
    fun `begun in the middle of a drive, the trip is only what was seen`() {
        drive(0, 10, run = 48.0)
        assertThat(live().km).isWithin(.01).of(10.0)
        assertThat(live().averageKmh).isAnyOf(59, 60)
    }

    @Test
    fun `the last trip's km that the counter still shows are not counted again`() {
        drive(0, 1)
        off(2 * MINUTE)
        off(13 * MINUTE)
        assertThat(ended.single().km).isWithin(.01).of(1.0)
        repeat(5) { read(TripReading(60 * MINUTE + it * 2_000L, true, 0, runKm = 1.0)) }
        assertThat(live().km).isWithin(1e-9).of(0.0)
        drive(61, 64)
        assertThat(live().km).isWithin(.05).of(3.0)
    }

    @Test
    fun `a counter that is wrong once adds nothing, and one that jumps adds nothing either`() {
        val fuel = Counter()
        listOf(120.0, 120.1, 6_553.4, 120.2, 0.0, 120.3).forEach { fuel.read(it, 0.0, 10.0) }
        assertThat(fuel.total).isWithin(1e-6).of(.3)
        // Cleared by the driver: it counts on from 0.
        listOf(0.0, .1, .2).forEach { fuel.read(it, 0.0, 10.0) }
        assertThat(fuel.total).isWithin(1e-6).of(.5)
        // The car's service answers 0 before it has the value.
        val run = Counter()
        listOf(0.0, 0.0, 23.4, 23.5, 23.6).forEach { run.read(it, .1, .5) }
        assertThat(run.total).isWithin(1e-6).of(.1)
    }

    @Test
    fun `reads that failed lose no distance and no time beyond a moment`() {
        drive(0, 20) { km -> if (km in 5.0..6.0) TripReading(timeMs) else if (km in 8.0..9.0) copy(runKm = null) else this }
        assertThat(live().km).isWithin(.01).of(20.0)
        assertThat(live().drivingMs).isIn(Range.closed(19 * MINUTE + 50_000, 20 * MINUTE + 10_000))
    }

    @Test
    fun `without the fine counter the odometer gives the distance, and without both the speed`() {
        drive(0, 20, run = null) { km -> copy(odometerKm = 1_000.0 + km.toInt()) }
        assertThat(live().km).isWithin(1e-9).of(20.0)
        tracker.open = null
        drive(100, 120, run = null)
        assertThat(live().km).isWithin(.1).of(20.0)
    }

    @Test
    fun `the odometer takes over when the fine counter missed some`() {
        drive(0, 20, run = null) { km -> copy(odometerKm = 1_000.0 + km.toInt(), runKm = km.takeIf { it > 12 }) }
        assertThat(live().km).isWithin(1e-9).of(20.0)
    }

    @Test
    fun `killed in the middle, it goes on from the car's counters and keeps its average`() {
        drive(0, 10) { km -> copy(fuelL = 100 + km / 10, charge = 80 - km, fine = true, engineOn = false) }
        kill()
        // Four minutes and as many km that nobody saw.
        drive(14, 20, run = 14.0) { km -> copy(fuelL = 101.4 + km / 10, charge = 66 - km, fine = true, engineOn = false) }
        val trip = live()
        assertThat(trip.startMs).isEqualTo(0)
        assertThat(trip.km).isWithin(.01).of(20.0)
        assertThat(trip.averageKmh).isAnyOf(59, 60)
        assertThat(trip.litres).isWithin(.01).of(2.0)
        assertThat(trip.kwh).isWithin(.01).of(.2 * OpenTrip.BATTERY_KWH)
        // Nobody knows what moved the car over those four km.
        assertThat(trip.electricKm).isNull()
        assertThat(trip.kwhPer100).isNull()
    }

    @Test
    fun `a head unit that starts again in mid-drive and first says "off" loses no distance`() {
        drive(0, 10)
        kill()
        // The service is up, and the car has sent nothing yet.
        off(12 * MINUTE)
        drive(12, 15, run = 12.0) { copy(timeMs = timeMs + 2_000) }
        assertThat(live().startMs).isEqualTo(0)
        assertThat(live().km).isWithin(.01).of(15.0)
        assertThat(live().averageKmh).isAnyOf(59, 60)
    }

    @Test
    fun `killed while parked, it ends where it was parked`() {
        drive(0, 10)
        off(11 * MINUTE)
        kill()
        read(TripReading(500 * MINUTE, true, 0, runKm = 0.0))
        assertThat(ended.single().endMs).isEqualTo(11 * MINUTE)
    }

    @Test
    fun `on the battery alone`() {
        drive(0, 20) { km -> copy(charge = 80 - km, fine = true, fuelL = 50.0, engineOn = false) }
        val trip = live()
        assertThat(trip.kwh).isWithin(1e-6).of(3.66)
        assertThat(trip.kwhPer100).isWithin(.01).of(18.3)
        assertThat(trip.electricKm).isWithin(1e-6).of(20.0)
        assertThat(trip.litres).isEqualTo(0.0)
        assertThat(trip.kmPerL).isNull()
    }

    @Test
    fun `what the engine charged is its distance, and no use of the battery's own`() {
        // 10 km that take 10 %, then 10 km on the engine, which also puts 5 % back.
        drive(0, 20) { km ->
            val onEngine = maxOf(0.0, km - 10)
            copy(charge = 80 - minOf(km, 10.0) + onEngine / 2, fine = true, fuelL = 50 + onEngine / 10, engineOn = km > 10)
        }
        val trip = live()
        assertThat(trip.kwh).isWithin(.05).of(.05 * OpenTrip.BATTERY_KWH)
        assertThat(trip.electricKm).isWithin(.05).of(10.0)
        assertThat(trip.kwhPer100).isWithin(.3).of(18.3)
        // 5 % is good for another 5 km.
        assertThat(trip.kmPerL).isWithin(.2).of(15.0)
    }

    @Test
    fun `a plug at a stop is not the trip's, whether it was seen or not`() {
        fun TripReading.at(charge: Double) = copy(charge = charge, fine = true, engineOn = false)
        drive(0, 5) { km -> at(50 - km) }
        // Ten minutes with the ignition on: 3 % more.
        for (i in 1..300L) read(TripReading(5 * MINUTE + i * 2_000, true, 0, runKm = 5.0).at(45 + i / 100.0))
        assertThat(live().kwh).isWithin(.01).of(.05 * OpenTrip.BATTERY_KWH)
        drive(16, 18, run = 5.0) { km -> at(48 - km) }
        off(19 * MINUTE)
        // And 6 % while the ignition was off.
        drive(27, 30) { km -> at(52 - km) }
        assertThat(live().kwh).isWithin(.01).of(.10 * OpenTrip.BATTERY_KWH)
    }

    @Test
    fun `a gauge of whole percents that wavers uses nothing`() {
        drive(0, 3) { km -> copy(charge = if ((km * 30).toInt() % 3 == 1) 59.0 else 60.0) }
        assertThat(live().kwh).isWithin(1e-9).of(0.0)
    }

    @Test
    fun `a fine reading that is missing now and then is waited for`() {
        drive(0, 10) { km -> if ((km * 30).toInt() % 7 == 3) copy(charge = 79.0) else copy(charge = 80 - km, fine = true) }
        assertThat(live().kwh).isWithin(.02).of(.10 * OpenTrip.BATTERY_KWH)
    }

    @Test
    fun `what was not read over the whole trip is unknown`() {
        drive(0, 20)
        assertThat(live().kwh).isNull()
        assertThat(live().litres).isNull()
        assertThat(live().electricKm).isNull()
        tracker.open = null
        // The one came late, the other went away.
        drive(100, 120) { km -> copy(charge = (80 - km).takeIf { km > 5 }, fine = true, fuelL = (50 + km).takeIf { km < 15 }) }
        assertThat(live().kwh).isNull()
        assertThat(live().litres).isNull()
    }

    @Test
    fun `the line has even steps and a limit, however long the trip`() {
        drive(0, 2)
        assertThat(live().speeds).hasSize(21)
        tracker.open = null
        drive(10, 300)
        assertThat(live().speeds.size).isIn(20..OpenTrip.MAX_SPEEDS)
        assertThat(live().speeds.toSet()).containsExactly(60f)
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
