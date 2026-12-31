package com.carlosrpg.cardeck.car

import androidx.annotation.StringRes
import app.jconfig.carbus.carinfo.AssistIds
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.ClimateSwitch
import app.jconfig.carbus.carinfo.FanSpec
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.Gear
import app.jconfig.carbus.carinfo.NewEnergyIds
import app.jconfig.carbus.carinfo.OutsideTempSpec
import app.jconfig.carbus.carinfo.RangeCodec
import app.jconfig.carbus.carinfo.ReadOnlyCounters
import app.jconfig.carbus.carinfo.RegenLevel
import app.jconfig.carbus.carinfo.TelemetryIds
import app.jconfig.carbus.carinfo.VDEventCarInfo
import com.carlosrpg.cardeck.R

/** One snapshot of the car. Null: the car gave no value, or nothing that is shown needs it. */
data class CarState(
    /** The higher of the car's two speed items. One of them reads 0 on the move, so a low value proves nothing: see [displaySpeedKmh]. */
    val speedKmh: Int? = null,
    /** The speed on the car's display, the only reading that proves the car is slow. None at a stop. */
    val displaySpeedKmh: Int? = null,

    /** By GPS, when there is one: only another reason to say no. Never shown, and never proof that the car is slow. See [GpsSpeed]. */
    val gpsSpeedKmh: Int? = null,
    val ignitionOn: Boolean? = null,
    val gear: Gear = Gear.UNKNOWN,
    /** 15 and 31 are the panel's LO and HI, one step outside the range that can be set. */
    val cabinTempC: Int? = null,
    /** The passenger zone's; it differs from [cabinTempC] only while [sync] is off. */
    val passengerTempC: Int? = null,
    /** 0: the climate system is off. */
    val fanLevel: Int? = null,
    val climateOn: Boolean? = null,
    val acOn: Boolean? = null,
    val autoClimate: Boolean? = null,
    val recirculation: Boolean? = null,
    val sync: Boolean? = null,
    /** The windscreen's. */
    val defrost: Boolean? = null,
    val outsideTempC: Int? = null,
    /** As the car sent it, so also for a mode the deck does not offer (snow, mud, sand, off-road): [driveMode] is then null. */
    val driveModeCode: Int? = null,
    /** The car is in its "EV+" power mode, in which its own page does not let the drive mode leave Eco. */
    val evPlus: Boolean? = null,
    val batteryMode: BatteryMode? = null,
    val holdTarget: Int? = null,
    val regen: RegenLevel? = null,
    val batterySoc: Int? = null,
    val chargeLimit: Int? = null,
    val electricRangeKm: Int? = null,
    val fuelPercent: Int? = null,
    val fuelRangeKm: Int? = null,
    val aeb: Boolean? = null,
    val collisionWarning: FcwLevel? = null,
    val autoHold: Boolean? = null,
    val laneKeep: Boolean? = null,
    /** kPa: front left, front right, rear left, rear right; null for a wheel with no reading. */
    val tyreKpa: List<Double?>? = null,
    /** The car's pressure warning, in the same order. */
    val tyreAlerts: List<Boolean>? = null,
    val odometerKm: Double? = null,
    /** Since the ignition was switched on. */
    val runKm: Double? = null,
    /** Trip B: since the driver last cleared it. Only ever read. */
    val tripBKm: Double? = null,
    val tripBKwh: Double? = null,
    val tripBFuel: Double? = null,
    /** The car's own averages over the last 50 km, as its energy page shows them: kWh/100 km, and L/100 km. */
    val last50Kwh: Double? = null,
    val last50Fuel: Double? = null,
) {
    val driveMode get() = DriveMode.entries.find { it.code == driveModeCode }
}

/**
 * `ID_DRIVE_MODE`, the same code read and written. Which modes a car has depends on its factory configuration (some have only Eco and
 * Sport, or no Eco), and only Eco has been seen on this car: that a mode is listed here does not prove the car has it.
 */
enum class DriveMode(val code: Int, @param:StringRes val label: Int) {
    ECO(0, R.string.drive_eco), NORMAL(1, R.string.drive_normal), SPORT(2, R.string.drive_sport),
}

/** What is read together: a card or a bar asks for the groups it shows. */
enum class CarGroup {
    /** Only for a tap whose gate needs the gear as it is now. Anything that shows the gear has it in every state, from CarSignals. */
    GEAR,
    DRIVE, CLIMATE, OUTSIDE, MODES, ENERGY, ASSIST, TYRES, TRIP, LAST_50,
}

private const val READONLY = VDEventCarInfo.MODULE_READONLY_INFO
private const val ENERGY = VDEventCarInfo.MODULE_NEW_ENERGY
private const val HVAC = VDEventCarInfo.MODULE_HVAC

/**
 * Every CarInfo item the deck reads. [bytes]: the value is an array, and a single read
 * gives only its first byte. [value] is what it is decoded to, for the diagnostics.
 */
enum class Item(
    val module: Int, val id: Int, val group: CarGroup, @param:StringRes val label: Int, val unit: String = "", val bytes: Boolean = false,
    val value: (CarState) -> Any?,
) {
    GEAR(READONLY, TelemetryIds.ITEM_GEAR, CarGroup.GEAR, R.string.car_gear, value = { it.gear.name }),

    /** Reads 0 on the J7 while driving; [DISPLAY_SPEED] is the one that moves. */
    SPEED(READONLY, TelemetryIds.ITEM_CAR_SPEED, CarGroup.DRIVE, R.string.car_speed, "km/h", value = { it.speedKmh }),

    /** `ID_SPEED_GAUGE_DISPLAY`: the speed on the car's display, km/h in two bytes. It has no reading at a stop. */
    DISPLAY_SPEED(READONLY, 119, CarGroup.DRIVE, R.string.car_display_speed, "km/h", true, { it.displaySpeedKmh }),
    IGNITION(READONLY, AssistIds.ITEM_POWER_MODE, CarGroup.DRIVE, R.string.car_ignition, value = { it.ignitionOn }),

    TEMP(HVAC, CabinTempSpec.ITEM_READ, CarGroup.CLIMATE, R.string.car_temp, value = { it.cabinTempC?.let(::temperatureText) }),
    PASSENGER_TEMP(
        HVAC, CabinTempSpec.ITEM_PASSENGER_READ, CarGroup.CLIMATE, R.string.car_passenger_temp,
        value = { it.passengerTempC?.let(::temperatureText) },
    ),
    FAN(HVAC, FanSpec.ITEM_READ, CarGroup.CLIMATE, R.string.car_fan, value = { it.fanLevel }),
    CLIMATE(HVAC, ClimateSwitch.POWER.item, CarGroup.CLIMATE, R.string.car_climate, value = { it.climateOn }),
    AC(HVAC, ClimateSwitch.AC.item, CarGroup.CLIMATE, R.string.car_ac, value = { it.acOn }),
    AUTO(HVAC, ClimateSwitch.AUTO.item, CarGroup.CLIMATE, R.string.car_auto, value = { it.autoClimate }),
    RECIRCULATION(HVAC, ClimateSwitch.RECIRCULATION.item, CarGroup.CLIMATE, R.string.car_recirculation, value = { it.recirculation }),
    SYNC(HVAC, ClimateSwitch.SYNC.item, CarGroup.CLIMATE, R.string.car_sync, value = { it.sync }),

    /** `ID_AC_MAX_FRONT_DEFOREST`: reads 1 = on, written 1 = on, 2 = off, by the stock climate panel. Not yet seen on the car. */
    DEFROST(HVAC, 24, CarGroup.CLIMATE, R.string.car_defrost, value = { it.defrost }),
    OUTSIDE(HVAC, OutsideTempSpec.ITEM_ID, CarGroup.OUTSIDE, R.string.car_outside, "°C", value = { it.outsideTempC }),

    DRIVE_MODE(ENERGY, TelemetryIds.ITEM_DRIVE_MODE, CarGroup.MODES, R.string.car_drive_mode, value = { it.driveMode }),

    /** `ID_HCU_POWER_MODE`: 3 is "EV+" for the stock settings. Not yet seen on the car. */
    POWER_MODE(ENERGY, 9, CarGroup.MODES, R.string.car_ev_plus, value = { it.evPlus }),
    BATTERY_MODE(ENERGY, NewEnergyIds.ITEM_SOC_MANAGER_TYPE, CarGroup.MODES, R.string.car_battery_mode, value = { it.batteryMode }),
    HOLD_TARGET(ENERGY, NewEnergyIds.ITEM_SOC_TARGET, CarGroup.MODES, R.string.car_hold_target, "%", value = { it.holdTarget }),
    REGEN(ENERGY, NewEnergyIds.ITEM_ENERGY_RECYCLE_LEVEL, CarGroup.MODES, R.string.car_regen, value = { it.regen }),

    SOC(ENERGY, TelemetryIds.ITEM_BATTERY_SOC, CarGroup.ENERGY, R.string.car_soc, "%", value = { it.batterySoc }),
    CHARGE_LIMIT(ENERGY, NewEnergyIds.ITEM_CHARGING_STOP_SOC, CarGroup.ENERGY, R.string.car_charge_limit, "%", value = { it.chargeLimit }),
    ELECTRIC_RANGE(
        ENERGY, NewEnergyIds.ITEM_ELECTRIC_RANGE, CarGroup.ENERGY, R.string.car_electric_range, "km", true, { it.electricRangeKm },
    ),
    FUEL(READONLY, TelemetryIds.ITEM_FUEL_PERCENT, CarGroup.ENERGY, R.string.car_fuel, "%", true, { it.fuelPercent }),
    FUEL_RANGE(READONLY, TelemetryIds.ITEM_RANGE_KM, CarGroup.ENERGY, R.string.car_fuel_range, "km", true, { it.fuelRangeKm }),

    AEB(AssistIds.MODULE, AssistIds.ITEM_AEB, CarGroup.ASSIST, R.string.car_aeb, value = { it.aeb }),
    COLLISION_WARNING(AssistIds.MODULE, FcwLevel.ITEM, CarGroup.ASSIST, R.string.car_collision_warning, "", true, { it.collisionWarning }),
    AUTO_HOLD(AssistIds.MODULE, AssistIds.ITEM_AUTO_HOLD, CarGroup.ASSIST, R.string.car_auto_hold, value = { it.autoHold }),
    LANE(AssistIds.MODULE, AssistIds.ITEM_LANE_DEPARTURE_PREVENTION, CarGroup.ASSIST, R.string.car_lane, value = { it.laneKeep }),

    /** `ID_TIRE_PRESSURE`: a byte per wheel, see [tyreKpa]. The owner has seen them right in QuickSettings. */
    TYRES(READONLY, 140, CarGroup.TYRES, R.string.car_tyres, "kPa", true, { it.tyreKpa }),

    /** `ID_TIRE_PRESSURE_WARNING`: one bit per wheel, as the stock settings and launcher read it. Not yet seen on the car. */
    TYRE_WARNING(READONLY, 95, CarGroup.TYRES, R.string.car_tyre_warning, value = { it.tyreAlerts }),

    ODOMETER(READONLY, ReadOnlyCounters.ITEM_GRAND_TOTAL_KM, CarGroup.TRIP, R.string.car_odometer, "km", true, { it.odometerKm }),
    RUN(READONLY, ReadOnlyCounters.ITEM_DISTANCE_AFTER_RUNNING, CarGroup.TRIP, R.string.car_run, "km", true, { it.runKm }),
    TRIP_B(READONLY, ReadOnlyCounters.ITEM_DISTANCE_AFTER_CLEAR, CarGroup.TRIP, R.string.car_trip_b, "km", true, { it.tripBKm }),
    TRIP_B_KWH(
        READONLY, ReadOnlyCounters.ITEM_POWER_AFTER_CLEAR, CarGroup.TRIP, R.string.car_trip_b_kwh, "kWh/100 km", true, { it.tripBKwh },
    ),

    /** `ReadOnlyID` 37: average fuel use since Trip B was cleared, tenths of L/100 km in two bytes, all ones when there is none. */
    TRIP_B_FUEL(READONLY, 37, CarGroup.TRIP, R.string.car_trip_b_fuel, "L/100 km", true, { it.tripBFuel }),

    /** Named for the ignition cycle, but it is what the car shows as its last 50 km. */
    LAST_50_KWH(
        READONLY, ReadOnlyCounters.ITEM_POWER_AFTER_RUNNING, CarGroup.LAST_50, R.string.car_last50_kwh, "kWh/100 km", true,
        { it.last50Kwh },
    ),

    /** `ID_AVERAGE_OIL_CONSUMPTION_RECENTLY_50KM`: encoded as [TRIP_B_FUEL]. */
    LAST_50_FUEL(READONLY, 36, CarGroup.LAST_50, R.string.car_last50_fuel, "L/100 km", true, { it.last50Fuel }),
}

/** What the stock settings makes of a drive mode it does not know. */
private const val NO_MODE = 0xFF

/** The step of the car's tyre sensors, as its own instrument cluster converts them. */
private const val KPA_PER_TYRE_STEP = 1.373

/** All ones means no reading, and zero is taken as none too; null while the car has sent nothing. */
internal fun tyreKpa(raw: IntArray): List<Double?>? = raw.takeIf { it.size >= 4 }?.take(4)
    ?.map { b -> (b and 0xFF).takeIf { it in 1..254 }?.let { it * KPA_PER_TYRE_STEP } }

/** Two bytes, high first; all ones when there is no reading. A failed read of an array arrives as a single 0. */
private fun twoBytes(raw: IntArray) = RangeCodec.be16(raw)?.takeIf { it != 0xFFFF }

/**
 * [previous] with the [groups] taken from [raw], where an item that could not be read is missing. Before the car has sent an item its
 * service answers 0, which for some (regeneration, recirculation, drive mode) is also a real value: that cannot be told apart.
 */
internal fun decode(previous: CarState, raw: Map<Item, List<Int>>, groups: Set<CarGroup>): CarState {
    fun one(item: Item) = raw[item]?.firstOrNull()
    fun bytes(item: Item) = raw[item]?.toIntArray() ?: IntArray(0)
    fun percent(item: Item) = one(item)?.takeIf { it in 1..100 }
    fun temp(item: Item) = one(item)?.let(CabinTempSpec::toCelsius)?.takeIf(CabinTempSpec::isValid)
    fun counter(item: Item, scale: Double) = ReadOnlyCounters.decodeCounter(bytes(item), scale)
    fun switch(which: ClimateSwitch, item: Item) = which.isOn(one(item))
    fun assist(item: Item) = AssistIds.isOn(item.id, one(item))
    // What the stock pages ignore keeps the last value, as they do; a failed read does not.
    fun <T> kept(item: Item, last: T?, of: (Int) -> T?): T? = one(item)?.let { of(it) ?: last }

    return groups.fold(previous) { s, group ->
        when (group) {
            CarGroup.GEAR -> s.copy(gear = Gear.fromCode(one(Item.GEAR)))
            CarGroup.DRIVE -> s.copy(
                // The higher of the two: a gate checked against it can only get stricter.
                speedKmh = listOfNotNull(one(Item.SPEED), twoBytes(bytes(Item.DISPLAY_SPEED))).maxOrNull(),
                displaySpeedKmh = twoBytes(bytes(Item.DISPLAY_SPEED)),
                ignitionOn = one(Item.IGNITION)?.let(AssistIds::ignitionOn),
            )
            CarGroup.CLIMATE -> s.copy(
                cabinTempC = temp(Item.TEMP),
                passengerTempC = temp(Item.PASSENGER_TEMP),
                fanLevel = one(Item.FAN)?.takeIf { it in 0..FanSpec.MAX },
                climateOn = switch(ClimateSwitch.POWER, Item.CLIMATE),
                acOn = switch(ClimateSwitch.AC, Item.AC),
                autoClimate = switch(ClimateSwitch.AUTO, Item.AUTO),
                recirculation = switch(ClimateSwitch.RECIRCULATION, Item.RECIRCULATION),
                sync = switch(ClimateSwitch.SYNC, Item.SYNC),
                defrost = one(Item.DEFROST)?.let { it == 1 },
            )
            CarGroup.OUTSIDE -> s.copy(outsideTempC = one(Item.OUTSIDE)?.takeIf { it > 0 }?.let(OutsideTempSpec::toCelsius))
            CarGroup.MODES -> s.copy(
                driveModeCode = one(Item.DRIVE_MODE)?.takeIf { it != NO_MODE },
                evPlus = one(Item.POWER_MODE)?.let { it == 3 },
                batteryMode = kept(Item.BATTERY_MODE, s.batteryMode, BatteryMode::fromStatus),
                holdTarget = kept(Item.HOLD_TARGET, s.holdTarget) { v -> v.takeIf { it in HOLD_RANGE } },
                regen = kept(Item.REGEN, s.regen, RegenLevel::fromStatus),
            )
            CarGroup.ENERGY -> s.copy(
                batterySoc = percent(Item.SOC),
                chargeLimit = percent(Item.CHARGE_LIMIT),
                electricRangeKm = RangeCodec.electricRangeKm(bytes(Item.ELECTRIC_RANGE)),
                fuelPercent = bytes(Item.FUEL).takeIf { it.size >= 2 || it.firstOrNull() != 0 }?.let { RangeCodec.fuelPercent(it, null) },
                fuelRangeKm = RangeCodec.fuelRangeKm(bytes(Item.FUEL_RANGE)),
            )
            CarGroup.ASSIST -> s.copy(
                aeb = assist(Item.AEB),
                collisionWarning = FcwLevel.of(bytes(Item.COLLISION_WARNING)),
                autoHold = assist(Item.AUTO_HOLD),
                laneKeep = assist(Item.LANE),
            )
            CarGroup.TYRES -> s.copy(
                tyreKpa = tyreKpa(bytes(Item.TYRES)),
                tyreAlerts = one(Item.TYRE_WARNING)?.takeIf { it in 0..15 }?.let { bits -> List(4) { bits shr it and 1 == 1 } },
            )
            CarGroup.TRIP -> s.copy(
                odometerKm = counter(Item.ODOMETER, 1.0),
                runKm = counter(Item.RUN, ReadOnlyCounters.TENTHS),
                tripBKm = counter(Item.TRIP_B, ReadOnlyCounters.TENTHS),
                tripBKwh = ReadOnlyCounters.decodeAveragePower(bytes(Item.TRIP_B_KWH)),
                tripBFuel = twoBytes(bytes(Item.TRIP_B_FUEL))?.let { it / 10.0 },
            )
            CarGroup.LAST_50 -> s.copy(
                last50Kwh = ReadOnlyCounters.decodeAveragePower(bytes(Item.LAST_50_KWH)),
                last50Fuel = twoBytes(bytes(Item.LAST_50_FUEL))?.let { it / 10.0 },
            )
        }
    }
}
