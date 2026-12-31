package com.carlosrpg.cardeck.car

import app.jconfig.carbus.carinfo.AssistIds
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.ClimateSwitch
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.OutsideTempSpec
import app.jconfig.carbus.carinfo.RegenLevel
import app.jconfig.carbus.carinfo.TelemetryIds
import app.jconfig.carbus.carinfo.VDEventCarInfo
import app.jconfig.carbus.mock.MockCarBus

/** A plausible parked plug-in hybrid. Writes go through the library's map from command to status codes and read back. */
class MockCar(private val car: MockCarBus = MockCarBus()) : CarBus by car {
    /** Nothing answers, except the gear: without it the deck would not be on the screen. */
    @Volatile var silent = false

    override fun getItemValueOrNull(module: Int, id: Int): Int? {
        val isGear = module == VDEventCarInfo.MODULE_READONLY_INFO && id == TelemetryIds.ITEM_GEAR
        return if (silent && !isGear) null else car.getItemValue(module, id)
    }

    // A single 0 is what the car's client answers when a read fails.
    override fun getItemValues(module: Int, id: Int): IntArray = if (silent) intArrayOf(0) else car.getItemValues(module, id)

    /** As the real one: the speed item stays at 0, and the display's has no reading at a stop. */
    fun setSpeed(kmh: Int) = put(Item.DISPLAY_SPEED, if (kmh == 0) 0xFF else kmh shr 8, if (kmh == 0) 0xFF else kmh and 0xFF)

    /** LO and HI too, which no control of the deck asks for. */
    fun setTemperature(celsius: Int) = car.sendItemValue(VDEventCarInfo.MODULE_HVAC, CabinTempSpec.ITEM_WRITE, CabinTempSpec.toRaw(celsius))

    fun setIgnition(on: Boolean) = put(Item.IGNITION, if (on) 2 else 0)

    fun put(item: Item, vararg values: Int) =
        if (item.bytes) car.sendItemValues(item.module, item.id, values) else car.sendItemValue(item.module, item.id, values.single())

    init {
        setSpeed(0)
        setIgnition(true)
        car.sendItemValue(VDEventCarInfo.MODULE_HVAC, CabinTempSpec.ITEM_PASSENGER_WRITE, CabinTempSpec.toRaw(24))
        put(Item.CLIMATE, ClimateSwitch.POWER.command(true))
        put(Item.AC, ClimateSwitch.AC.command(true))
        put(Item.AUTO, ClimateSwitch.AUTO.command(false))
        put(Item.SYNC, ClimateSwitch.SYNC.command(false))
        put(Item.DEFROST, 2)
        put(Item.OUTSIDE, (14 + OutsideTempSpec.RAW_OFFSET) * 2)
        put(Item.DRIVE_MODE, DriveMode.NORMAL.code)
        put(Item.POWER_MODE, 2)
        put(Item.BATTERY_MODE, BatteryMode.FORCED.command)
        put(Item.HOLD_TARGET, 50)
        put(Item.REGEN, RegenLevel.MEDIUM.command)
        put(Item.SOC, 72)
        put(Item.CHARGE_LIMIT, 90)
        put(Item.ELECTRIC_RANGE, 0, 58)
        put(Item.FUEL, 0x01, 0xC2) // 45.0 %
        put(Item.FUEL_RANGE, 0x02, 0x2A) // 554 km
        put(Item.AEB, AssistIds.command(true))
        put(Item.COLLISION_WARNING, *FcwLevel.STANDARD.command(null))
        put(Item.AUTO_HOLD, AssistIds.command(true))
        put(Item.LANE, AssistIds.command(false))
        put(Item.TYRES, 181, 183, 176, 178) // 36 36 35 35 psi
        put(Item.TYRE_WARNING, 0)
        put(Item.ODOMETER, 0, 0, 0x30, 0x39) // 12345 km
        put(Item.RUN, 0, 0, 0, 87)
        put(Item.TRIP_B, 0, 0, 0x04, 0xD2) // 123.4 km
        put(Item.TRIP_B_KWH, 0, 158, 0, 0)
        put(Item.TRIP_B_FUEL, 0, 49)
        put(Item.LAST_50_KWH, 0, 163, 0, 0)
        put(Item.LAST_50_FUEL, 0, 54)
    }
}
