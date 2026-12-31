package com.carlosrpg.cardeck.trip

import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.VDEventCarInfo
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.car.MockCar
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class TripRecorderTest {
    @TempDir lateinit var dir: File
    private val scope = CoroutineScope(Dispatchers.Default)
    private val zone = ZoneId.of("America/Sao_Paulo")
    private val list get() = File(dir, "trips.json")
    private val open get() = File(dir, "trip-open.json")
    private var clock = 0L
    private var next: TripReading? = null
    private var prices = TripPrices()

    private fun recorder() = TripRecorder(TripStore(dir), scope, { next }, { prices }, { clock })

    @AfterEach
    fun stop() = scope.cancel()

    private fun at(day: Int, month: Int = 3, hour: Int = 12) =
        LocalDate.of(2026, month, day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private suspend fun TripRecorder.look(at: Long, r: TripReading?): Long {
        clock = at
        next = r?.copy(timeMs = at)
        return step()
    }

    /** At 60 km/h, with 1 % of the battery and a tenth of a litre for each km. */
    private suspend fun TripRecorder.drive(start: Long, km: Int) {
        for (i in 0..km * 30) {
            val done = i / 30.0
            look(start + i * 2_000L, TripReading(0, true, 60, runKm = done, charge = 90 - done, fine = true, fuelL = 100 + done / 10))
        }
    }

    private suspend fun TripRecorder.trip(start: Long, km: Int) {
        drive(start, km)
        look(start + km * 60_000L + 2_000, TripReading(0, false, 0))
        look(start + km * 60_000L + 2_000 + TripTracker.END_MS, TripReading(0, false, 0))
    }

    private fun trip(id: Int) = Trip("$id", id * 1_000L, id * 1_000L + 1, 1.0, 1)

    @Test
    fun `trips over days and months are kept, and add up`() = runBlocking {
        val first = recorder()
        first.trip(at(27, 2), 5)
        first.trip(at(1, hour = 9), 10)
        first.trip(at(2, hour = 8), 20)
        first.trip(at(2, hour = 23), 30)
        val again = recorder()
        again.look(at(3), null)
        assertThat(again.state.value).isEqualTo(first.state.value)
        val today = LocalDate.of(2026, 3, 2)
        fun km(period: Period) = again.state.value.newest.of(period, today, DayOfWeek.MONDAY, zone).sumOf { it.km }
        assertThat(km(Period.DAY)).isWithin(.1).of(50.0)
        assertThat(km(Period.WEEK)).isWithin(.1).of(50.0)
        assertThat(km(Period.MONTH)).isWithin(.1).of(60.0)
        assertThat(km(Period.ALL)).isWithin(.1).of(65.0)
        assertThat(again.state.value.trips.sum { it.litres }!!.value).isWithin(.05).of(6.5)
        assertThat(open.exists()).isFalse()
    }

    @Test
    fun `a kill in mid-trip goes on with the same trip`() = runBlocking<Unit> {
        recorder().drive(at(1), 10)
        val again = recorder()
        assertThat(again.look(at(1) + 10 * 60_000 + 20_000, TripReading(0, true, 60, runKm = 10.3))).isEqualTo(TripRecorder.DRIVING_MS)
        val now = again.state.value.current!!
        assertThat(now.id).isEqualTo("${at(1)}")
        assertThat(now.km).isWithin(.01).of(10.3)
        assertThat(again.state.value.trips).isEmpty()
        // Off for the night: it ended at that look, or at the last that was written.
        val morning = recorder()
        morning.look(at(2), null)
        assertThat(morning.state.value.trips.single().km).isWithin(.6).of(10.3)
        assertThat(morning.state.value.current).isNull()
    }

    @Test
    fun `it looks seldom while the car is off, and the trip shows once it moves`() = runBlocking<Unit> {
        val r = recorder()
        assertThat(r.look(1_000, TripReading(0, false, 0))).isEqualTo(TripRecorder.IDLE_MS)
        assertThat(r.look(11_000, null)).isEqualTo(TripRecorder.IDLE_MS)
        assertThat(open.exists()).isFalse()
        assertThat(r.look(21_000, TripReading(0, true, 0, runKm = 0.0))).isEqualTo(TripRecorder.DRIVING_MS)
        assertThat(r.state.value.current).isNull()
        r.look(23_000, TripReading(0, true, 20, runKm = .1))
        assertThat(r.state.value.current).isNotNull()
        assertThat(r.look(25_000, TripReading(0, false, 0))).isEqualTo(TripRecorder.IDLE_MS)
    }

    @Test
    fun `one trip or all of them can be deleted, for good, and not the one under way`() = runBlocking<Unit> {
        val r = recorder()
        r.trip(at(1), 5)
        r.trip(at(2), 6)
        r.trip(at(3), 7)
        r.drive(at(4), 2)
        r.delete("${at(2)}")
        withTimeout(10_000) { r.state.first { it.trips.size == 2 } }
        assertThat(TripStore(dir).load().map { it.id }).containsExactly("${at(1)}", "${at(3)}")
        r.clear()
        withTimeout(10_000) { r.state.first { it.trips.isEmpty() } }
        assertThat(r.state.value.current).isNotNull()
        assertThat(TripStore(dir).load()).isEmpty()
        assertThat(TripStore(dir).loadOpen()).isNotNull()
    }

    @Test
    fun `deleting before anything was read loses no other trip`() = runBlocking<Unit> {
        TripStore(dir).save(listOf(trip(1), trip(2)))
        val r = recorder()
        r.delete("1")
        withTimeout(10_000) { r.state.first { it.trips.isNotEmpty() } }
        assertThat(TripStore(dir).load()).containsExactly(trip(2))
    }

    @Test
    fun `the list has a limit, and the oldest go`() = runBlocking {
        TripStore(dir).save(List(TripRecorder.MAX_TRIPS) { trip(it) })
        val r = recorder()
        r.trip(at(1), 5)
        val trips = r.state.value.trips
        assertThat(trips).hasSize(TripRecorder.MAX_TRIPS)
        assertThat(trips.first().id).isEqualTo("1")
        assertThat(trips.last().id).isEqualTo("${at(1)}")
    }

    @Test
    fun `a file that cannot be read is kept, and a broken trip costs only itself`() {
        list.writeText("{\"trips\": [")
        assertThat(TripStore(dir).load()).isEmpty()
        assertThat(File(dir, "trips.json.bad").readText()).isEqualTo("{\"trips\": [")

        TripStore(dir).save(listOf(trip(1), trip(2)))
        list.writeText(list.readText().replace("\"id\":\"1\"", "\"no\":\"1\""))
        val broken = list.readText()
        assertThat(TripStore(dir).load()).containsExactly(trip(2))
        assertThat(File(dir, "trips.json.bad").readText()).isEqualTo(broken)

        open.writeText("{\"start\": 1}")
        assertThat(TripStore(dir).loadOpen()).isNull()
        assertThat(File(dir, "trip-open.json.bad").exists()).isTrue()
    }

    @Test
    fun `a list that could not be written is written later, and the ended trip stays on the disk meanwhile`() = runBlocking<Unit> {
        // A folder with something in it cannot be replaced by a file.
        File(list, "in the way").mkdirs()
        val r = recorder()
        r.trip(at(1), 5)
        assertThat(r.state.value.trips).hasSize(1)
        assertThat(open.exists()).isTrue()
        list.deleteRecursively()
        r.look(at(1, hour = 14), null)
        assertThat(TripStore(dir).load()).hasSize(1)
        // Or the next start would bring back a trip that was deleted meanwhile.
        assertThat(open.exists()).isFalse()
    }

    @Test
    fun `the cost is known only with a price for all that was used`() = runBlocking {
        assertThat(TripPrices().cost(0.0, 0.0)).isNull()
        assertThat(TripPrices(6.0, .9).cost(2.0, 3.0)).isWithin(1e-9).of(14.7)
        assertThat(TripPrices(litre = 6.0).cost(2.0, 3.0)).isNull()
        assertThat(TripPrices(kwh = .9).cost(0.0, 3.0)).isWithin(1e-9).of(2.7)
        assertThat(TripPrices(6.0, .9).cost(null, 3.0)).isNull()
        assertThat(TripPrices(6.0, .9).cost(2.0, -1.0)).isWithin(1e-9).of(12.0)
        assertThat(listOf("6,49", " 0.86 ", "6,", "0").map(::priceOf)).containsExactly(6.49, .86, 6.0, 0.0).inOrder()
        assertThat(listOf("-1", "abc", "NaN", "6.4.9", "1001").filterNot(::isWrong)).isEmpty()
        assertThat(listOf("", " ", "6,", "0").filter(::isWrong)).isEmpty()

        prices = TripPrices(6.0, 1.0)
        val r = recorder()
        r.trip(at(1), 10)
        // A later price does not change what a trip did cost.
        prices = TripPrices(9.0, 9.0)
        r.look(at(2), null)
        assertThat(r.state.value.trips.single().cost).isWithin(.1).of(6.0 + 1.83)
    }

    private class Bus(val car: MockCar = MockCar()) : CarBus by car {
        var reads = 0
        val sent = mutableListOf<Int>()

        override fun getItemValueOrNull(module: Int, id: Int) = car.getItemValueOrNull(module, id).also { reads++ }
        override fun getItemValues(module: Int, id: Int) = car.getItemValues(module, id).also { reads++ }
        override fun sendItemValue(module: Int, id: Int, value: Int) { sent += id }
        override fun sendItemValues(module: Int, id: Int, values: IntArray) { sent += id }
    }

    @Test
    fun `the car is read a little while it is off, and never written`() {
        val bus = Bus()
        bus.car.setSpeed(54)
        bus.car.sendItemValues(VDEventCarInfo.MODULE_NEW_ENERGY, 44, intArrayOf(0x1C, 0x3E)) // 72.30 %
        bus.car.sendItemValues(VDEventCarInfo.MODULE_READONLY_INFO, 24, intArrayOf(0, 0, 4, 0xD2))
        bus.car.sendItemValue(VDEventCarInfo.MODULE_NEW_ENERGY, 8, 11)
        val on = readTrip(bus, 7)
        assertThat(on.copy(runKm = null, fuelL = null)).isEqualTo(
            TripReading(7, true, 54, 12_345.0, charge = 72.3, fine = true, engineOn = true),
        )
        assertThat(on.runKm).isWithin(1e-9).of(8.7)
        assertThat(on.fuelL).isWithin(1e-6).of(123.4)
        // Far from the gauge it is something else.
        bus.car.put(Item.SOC, 40)
        assertThat(readTrip(bus, 7).charge).isEqualTo(40.0)

        // Not sent yet, which is not a distance.
        bus.car.put(Item.RUN, 0, 0, 0, 0)
        bus.car.put(Item.ODOMETER, 0, 0, 0, 0)
        assertThat(readTrip(bus, 7).runKm).isNull()
        assertThat(readTrip(bus, 7).odometerKm).isNull()
        bus.car.put(Item.ODOMETER, 0, 0, 0x30, 0x39)

        bus.car.setIgnition(false)
        bus.car.setSpeed(0)
        bus.reads = 0
        assertThat(readTrip(bus, 8)).isEqualTo(TripReading(8, false, 0, 12_345.0))
        assertThat(bus.reads).isEqualTo(4)
        bus.car.silent = true
        assertThat(readTrip(bus, 9)).isEqualTo(TripReading(9))
        assertThat(bus.sent).isEmpty()
    }
}
