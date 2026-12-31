package com.carlosrpg.cardeck.trip

import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.EnergyFlow
import app.jconfig.carbus.carinfo.EnergyFlowIds
import app.jconfig.carbus.carinfo.RangeCodec
import app.jconfig.carbus.carinfo.ReadOnlyCounters
import app.jconfig.carbus.carinfo.TelemetryIds
import app.jconfig.carbus.carinfo.VDEventCarInfo
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.car.decode
import kotlin.math.abs

/** One look at the car. Null: it did not say. */
data class TripReading(
    val timeMs: Long, val ignitionOn: Boolean? = null,
    /** 0 can also mean that only the speed item answered, which reads 0 on the move. */
    val speedKmh: Int? = null,
    /** Whole km. */
    val odometerKm: Double? = null,
    /** Since the ignition came on, in tenths of a km. */
    val runKm: Double? = null,
    /** A counter that only goes up, in tenths of a litre. */
    val fuelL: Double? = null,
    /** The battery's, in %. [fine]: in hundredths, else in whole ones. */
    val charge: Double? = null, val fine: Boolean = false,
    val engineOn: Boolean? = null,
)

/** Enough to see that the car was switched on or moves. */
private val LOOK = listOf(Item.IGNITION, Item.SPEED, Item.DISPLAY_SPEED, Item.ODOMETER)

/** The charge in hundredths of a percent, two bytes. Right on the car on practically every reading of the trips of QuickSettings. */
private const val FINE_CHARGE = 44

/** The gauge may be a little late, but further from it than this it is something else. */
private const val CHARGE_APART = 1.5
private const val MAX_FUEL_L = 10_000.0

/** Four items while the car is off, ten or eleven while it is on. It only reads. A distance of 0 is one that the car has not sent yet. */
internal fun readTrip(bus: CarBus, nowMs: Long): TripReading {
    fun decoded(items: List<Item>) = decode(
        CarState(),
        items.associateWith {
            if (it.bytes) bus.getItemValues(it.module, it.id).toList() else listOfNotNull(bus.getItemValueOrNull(it.module, it.id))
        }.filterValues { it.isNotEmpty() },
        setOf(CarGroup.DRIVE, CarGroup.TRIP, CarGroup.ENERGY),
    )

    val look = decoded(LOOK)
    val reading = TripReading(nowMs, look.ignitionOn, look.speedKmh, look.odometerKm?.takeIf { it > 0 })
    if (look.ignitionOn != true && (look.speedKmh ?: 0) == 0) return reading

    val energy = VDEventCarInfo.MODULE_NEW_ENERGY
    val more = decoded(listOf(Item.RUN, Item.SOC))
    val soc = more.batterySoc?.toDouble()
    val fine = RangeCodec.be16(bus.getItemValues(energy, FINE_CHARGE))?.let { it / 100.0 }
        ?.takeIf { soc != null && abs(it - soc) <= CHARGE_APART }
    val fourWheel = bus.getItemValueOrNull(EnergyFlowIds.MODULE_CAR_SETTING, EnergyFlowIds.ITEM_CAR_SETTING_DRIVE_FORM)
        ?.let { it in EnergyFlowIds.DRIVE_FORM_4WD }
    // The mode before the engine's own item, which was once seen at 1 on a trip that burnt no fuel.
    val engine = EnergyFlow.of(bus.getItemValueOrNull(energy, EnergyFlowIds.ITEM_ENERGY_FLOW_MODE), fourWheel)?.engineRunning
        ?: bus.getItemValueOrNull(VDEventCarInfo.MODULE_READONLY_INFO, TelemetryIds.ITEM_ENGINE_STATE)?.let { it == 1 }
    return reading.copy(
        runKm = more.runKm?.takeIf { it > 0 }, fuelL = ReadOnlyCounters.fuelL(bus)?.takeIf { it < MAX_FUEL_L },
        charge = fine ?: soc, fine = fine != null, engineOn = engine,
    )
}
