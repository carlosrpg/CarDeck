package com.carlosrpg.cardeck.car

import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.Gear
import app.jconfig.carbus.carinfo.RegenLevel
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class DecodeTest {
    private val all = CarGroup.entries.toSet()

    private fun read(car: MockCar) = Item.entries.associateWith {
        if (it.bytes) car.getItemValues(it.module, it.id).toList() else listOfNotNull(car.getItemValueOrNull(it.module, it.id))
    }

    private fun decode(vararg raw: Pair<Item, List<Int>>, previous: CarState = CarState()) =
        decode(previous, raw.toMap(), raw.mapTo(HashSet()) { it.first.group })

    @Test
    fun `the simulated car gives every value`() {
        val s = decode(CarState(), read(MockCar()), all)
        // Parked: the display has no speed then.
        (Item.entries - Item.DISPLAY_SPEED).forEach { assertThat(it.value(s)).isNotNull() }
        assertThat(s.speedKmh).isEqualTo(0)
        assertThat(s.outsideTempC).isEqualTo(14)
        assertThat(s.regen).isEqualTo(RegenLevel.MEDIUM)
        assertThat(s.batteryMode).isEqualTo(BatteryMode.FORCED)
        assertThat(s.fuelRangeKm).isEqualTo(554)
        assertThat(s.fuelPercent).isEqualTo(45)
        assertThat(s.odometerKm).isEqualTo(12345.0)
        assertThat(s.tripBKm!!).isWithin(0.001).of(123.4)
        assertThat(s.last50Kwh!!).isWithin(0.001).of(16.3)
        assertThat(s.last50Fuel!!).isWithin(0.001).of(5.4)
        assertThat(s.collisionWarning).isEqualTo(FcwLevel.STANDARD)
    }

    @Test
    fun `a car that does not answer has no value, not the last one nor zero`() {
        val before = decode(CarState(), read(MockCar()), all)
        assertThat(decode(before, emptyMap(), all)).isEqualTo(CarState())
        // A failed read of an array arrives as a single 0.
        // The mock keeps its gear.
        val silent = decode(before, read(MockCar().apply { silent = true }), all)
        assertThat(silent.copy(gear = Gear.UNKNOWN)).isEqualTo(CarState())
    }

    @Test
    fun `the speed is the higher of the two items, and the display's has no reading at a stop`() {
        assertThat(decode(Item.SPEED to listOf(0), Item.DISPLAY_SPEED to listOf(0, 84)).speedKmh).isEqualTo(84)
        assertThat(decode(Item.SPEED to listOf(0), Item.DISPLAY_SPEED to listOf(0, 84)).displaySpeedKmh).isEqualTo(84)
        assertThat(decode(Item.SPEED to listOf(0), Item.DISPLAY_SPEED to listOf(0)).displaySpeedKmh).isNull()
        assertThat(decode(Item.SPEED to listOf(0), Item.DISPLAY_SPEED to listOf(0xFF, 0xFF)).displaySpeedKmh).isNull()
        assertThat(decode(Item.SPEED to listOf(90), Item.DISPLAY_SPEED to listOf(0, 84)).speedKmh).isEqualTo(90)
        assertThat(decode(Item.SPEED to listOf(0), Item.DISPLAY_SPEED to listOf(0xFF, 0xFF)).speedKmh).isEqualTo(0)
        assertThat(decode(Item.SPEED to listOf(0), Item.DISPLAY_SPEED to listOf(0)).speedKmh).isEqualTo(0)
        assertThat(decode(Item.DISPLAY_SPEED to listOf(0)).speedKmh).isNull()
    }

    @Test
    fun `a status the stock pages ignore keeps the last value`() {
        val before = CarState(regen = RegenLevel.HIGH, batteryMode = BatteryMode.SMART, holdTarget = 60)
        val s = decode(Item.REGEN to listOf(255), Item.BATTERY_MODE to listOf(2), Item.HOLD_TARGET to listOf(0), previous = before)
        assertThat(s.regen).isEqualTo(RegenLevel.HIGH)
        assertThat(s.batteryMode).isEqualTo(BatteryMode.SMART)
        assertThat(s.holdTarget).isEqualTo(60)
    }

    @Test
    fun `an unknown drive mode is no value`() {
        assertThat(decode(Item.DRIVE_MODE to listOf(2)).driveMode).isEqualTo(DriveMode.SPORT)
        assertThat(decode(Item.DRIVE_MODE to listOf(4)).driveMode).isNull()
        assertThat(decode(Item.DRIVE_MODE to listOf(4)).driveModeCode).isEqualTo(4)
        assertThat(decode(Item.DRIVE_MODE to listOf(0xFF)).driveModeCode).isNull()
        assertThat(listOf(15, 16, 30, 31).map(::temperatureText)).containsExactly("LO", "16 °C", "30 °C", "HI").inOrder()
    }

    @Test
    fun `each wheel is a byte in steps of 1,373 kPa, empty with no reading`() {
        val kpa = tyreKpa(intArrayOf(181, 255, 0, 100))!!
        assertThat(kpa[0]).isWithin(0.01).of(248.51)
        assertThat(kpa[1]).isNull()
        assertThat(kpa[2]).isNull()
        assertThat(kpa[3]).isWithin(0.01).of(137.3)
        assertThat(tyreKpa(intArrayOf(0))).isNull() // what the car's service answers before the item arrives
    }

    @Test
    fun `the tyre warning is one bit per wheel, front left first`() {
        assertThat(decode(Item.TYRE_WARNING to listOf(0b0101)).tyreAlerts).containsExactly(true, false, true, false).inOrder()
    }

    @Test
    fun `only the groups that were read change`() {
        val before = CarState(outsideTempC = 20, batterySoc = 50)
        val s = decode(before, mapOf(Item.SOC to listOf(51)), setOf(CarGroup.ENERGY))
        assertThat(s.outsideTempC).isEqualTo(20)
        assertThat(s.batterySoc).isEqualTo(51)
    }
}
