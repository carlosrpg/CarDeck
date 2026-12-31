package com.carlosrpg.cardeck.car

import androidx.annotation.StringRes
import app.jconfig.carbus.carinfo.AssistIds
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.FanSpec
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.NewEnergyIds
import com.carlosrpg.cardeck.R

/** What the car's rules say to a tap. */
sealed interface Verdict {
    /** Sent. [hint]: why it was not the next value in order but the one after it. */
    data class Allowed(val hint: Reason? = null) : Verdict

    /** Nothing was sent: ask, and call again with `confirmed` when the driver taps a second time. */
    data object Confirm : Verdict

    data class Refused(val reason: Reason) : Verdict
}

enum class Reason(@param:StringRes val text: Int) {
    NOT_CONNECTED(R.string.refused_not_connected),
    NO_VALUE(R.string.refused_no_value),
    IGNITION_OFF(R.string.refused_ignition),
    TOO_FAST(R.string.refused_speed),
    NOT_SPLIT(R.string.refused_not_split),
    NOT_FORCED(R.string.refused_not_forced),
    ECO_ONLY(R.string.refused_eco_only),
}

/**
 * The driving aids that are on or off, with the gates of the car's own page: all need the ignition on; emergency braking also needs
 * the car below 10 km/h, both ways; [confirmOff] ones ask before switching off.
 */
enum class Assist(val item: Item, val confirmOff: Boolean, val maxSpeedKmh: Int? = null) {
    AEB(Item.AEB, confirmOff = true, maxSpeedKmh = AssistIds.AEB_MAX_SPEED_KMH),
    AUTO_HOLD(Item.AUTO_HOLD, confirmOff = false),
    LANE(Item.LANE, confirmOff = true),
}

val TEMP_RANGE = CabinTempSpec.MIN..CabinTempSpec.MAX
val FAN_RANGE = FanSpec.MIN..FanSpec.MAX
val HOLD_RANGE = NewEnergyIds.SOC_TARGET_MIN..NewEnergyIds.SOC_TARGET_MAX

/** Null when there is nothing further that way: from HI, "more" must not come down to the top of the range. */
internal fun stepped(from: Int, by: Int, range: IntRange): Int? = (from + by).coerceIn(range).takeIf { (it - from) * by > 0 }

/** For what the car lets anybody change at any time, regeneration in motion included: only an unknown value takes no touch. */
internal fun openGate(value: Any?): Verdict = if (value == null) Verdict.Refused(Reason.NO_VALUE) else Verdict.Allowed()

internal fun passengerGate(car: CarState): Verdict =
    if (car.sync == true) Verdict.Refused(Reason.NOT_SPLIT) else openGate(car.passengerTempC?.takeIf { car.sync != null })

/** The hold target only works in Forced. */
internal fun holdGate(car: CarState): Verdict = when (car.batteryMode) {
    null -> Verdict.Refused(Reason.NO_VALUE)
    BatteryMode.FORCED -> openGate(car.holdTarget)
    else -> Verdict.Refused(Reason.NOT_FORCED)
}

/** As the car's own page (QuickSettings has no drive mode): the ignition on, and in EV+ nothing but Eco. */
internal fun driveModeGate(mode: DriveMode, car: CarState): Verdict = when {
    car.driveMode == null -> Verdict.Refused(Reason.NO_VALUE)
    car.ignitionOn != true -> ignitionRefused(car)
    car.evPlus == null -> Verdict.Refused(Reason.NO_VALUE)
    car.evPlus && car.driveMode == DriveMode.ECO && mode != DriveMode.ECO -> Verdict.Refused(Reason.ECO_ONLY)
    else -> Verdict.Allowed()
}

/** To switch [assist] to [on]. What cannot be told counts against it. */
internal fun assistGate(assist: Assist, on: Boolean, confirmed: Boolean, car: CarState): Verdict = when {
    assist.item.value(car) == null -> Verdict.Refused(Reason.NO_VALUE)
    car.ignitionOn != true -> ignitionRefused(car)
    assist.maxSpeedKmh != null && car.speedKmh == null -> Verdict.Refused(Reason.NO_VALUE)
    assist.maxSpeedKmh != null && car.speedKmh!! >= assist.maxSpeedKmh -> Verdict.Refused(Reason.TOO_FAST)
    !on && assist.confirmOff && !confirmed -> Verdict.Confirm
    else -> Verdict.Allowed()
}

/**
 * Forward collision warning goes Off, Near, Standard, Far, Off. No confirmation, by the owner's choice. The car's own gates still
 * apply: ignition on, and the switch itself (to or from Off) only below 10 km/h; the sensitivity can change at any speed. From Far at
 * speed it goes on to Near instead of Off, with the reason as a hint.
 */
internal fun warningGate(car: CarState): Verdict = when {
    car.collisionWarning == null -> Verdict.Refused(Reason.NO_VALUE)
    car.ignitionOn != true -> ignitionRefused(car)
    car.isSlow() -> Verdict.Allowed()
    car.collisionWarning == FcwLevel.OFF -> Verdict.Refused(if (car.speedKmh == null) Reason.NO_VALUE else Reason.TOO_FAST)
    car.collisionWarning == FcwLevel.FAR -> Verdict.Allowed(if (car.speedKmh == null) Reason.NO_VALUE else Reason.TOO_FAST)
    else -> Verdict.Allowed()
}

internal fun warningAfter(car: CarState): FcwLevel = when (car.collisionWarning) {
    FcwLevel.NEAR -> FcwLevel.STANDARD
    FcwLevel.STANDARD -> FcwLevel.FAR
    FcwLevel.FAR -> if (car.isSlow()) FcwLevel.OFF else FcwLevel.NEAR
    FcwLevel.OFF, null -> FcwLevel.NEAR
}

private fun CarState.isSlow() = speedKmh != null && speedKmh < AssistIds.AEB_MAX_SPEED_KMH

private fun ignitionRefused(car: CarState) = Verdict.Refused(if (car.ignitionOn == null) Reason.NO_VALUE else Reason.IGNITION_OFF)
