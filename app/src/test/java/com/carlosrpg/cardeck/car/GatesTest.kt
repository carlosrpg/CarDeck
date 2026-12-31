package com.carlosrpg.cardeck.car

import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.FcwLevel
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class GatesTest {
    private val sent = Verdict.Allowed()
    private fun no(reason: Reason) = Verdict.Refused(reason)
    private val car = CarState(
        speedKmh = 0, ignitionOn = true, aeb = true, autoHold = true, laneKeep = true, collisionWarning = FcwLevel.FAR,
        driveMode = DriveMode.ECO, evPlus = false, batteryMode = BatteryMode.FORCED, holdTarget = 50, passengerTempC = 22, sync = false,
    )

    @Test
    fun `emergency braking changes only below 10 km per hour, both ways`() {
        assertThat(assistGate(Assist.AEB, on = true, confirmed = false, car.copy(speedKmh = 9))).isEqualTo(sent)
        assertThat(assistGate(Assist.AEB, on = true, confirmed = false, car.copy(speedKmh = 10))).isEqualTo(no(Reason.TOO_FAST))
        assertThat(assistGate(Assist.AEB, on = false, confirmed = true, car.copy(speedKmh = 10))).isEqualTo(no(Reason.TOO_FAST))
        assertThat(assistGate(Assist.AEB, on = false, confirmed = true, car.copy(speedKmh = null))).isEqualTo(no(Reason.NO_VALUE))
        assertThat(assistGate(Assist.LANE, on = true, confirmed = false, car.copy(speedKmh = 120))).isEqualTo(sent)
    }

    @Test
    fun `switching a safety function off needs a second tap, auto hold does not`() {
        listOf(Assist.AEB, Assist.LANE).forEach {
            assertThat(assistGate(it, on = false, confirmed = false, car)).isEqualTo(Verdict.Confirm)
            assertThat(assistGate(it, on = false, confirmed = true, car)).isEqualTo(sent)
            assertThat(assistGate(it, on = true, confirmed = false, car)).isEqualTo(sent)
        }
        assertThat(assistGate(Assist.AUTO_HOLD, on = false, confirmed = false, car)).isEqualTo(sent)
    }

    @Test
    fun `no driving aid without the ignition, confirmed or not`() {
        Assist.entries.forEach {
            assertThat(assistGate(it, on = false, confirmed = true, car.copy(ignitionOn = false))).isEqualTo(no(Reason.IGNITION_OFF))
            assertThat(assistGate(it, on = false, confirmed = true, car.copy(ignitionOn = null))).isEqualTo(no(Reason.NO_VALUE))
        }
        assertThat(assistGate(Assist.LANE, on = true, confirmed = false, car.copy(laneKeep = null))).isEqualTo(no(Reason.NO_VALUE))
        assertThat(warningGate(car.copy(ignitionOn = false))).isEqualTo(no(Reason.IGNITION_OFF))
    }

    @Test
    fun `collision warning goes round, and skips Off at speed`() {
        assertThat(warningAfter(car.copy(collisionWarning = FcwLevel.OFF))).isEqualTo(FcwLevel.NEAR)
        assertThat(warningAfter(car.copy(collisionWarning = FcwLevel.NEAR))).isEqualTo(FcwLevel.STANDARD)
        assertThat(warningAfter(car.copy(collisionWarning = FcwLevel.STANDARD))).isEqualTo(FcwLevel.FAR)
        assertThat(warningAfter(car)).isEqualTo(FcwLevel.OFF)
        val fast = car.copy(speedKmh = 60)
        assertThat(warningAfter(fast)).isEqualTo(FcwLevel.NEAR)
        assertThat(warningGate(fast)).isEqualTo(Verdict.Allowed(Reason.TOO_FAST))
        assertThat(warningGate(fast.copy(collisionWarning = FcwLevel.NEAR))).isEqualTo(sent)
        assertThat(warningGate(fast.copy(collisionWarning = FcwLevel.OFF))).isEqualTo(no(Reason.TOO_FAST))
        assertThat(warningAfter(car.copy(speedKmh = null))).isEqualTo(FcwLevel.NEAR)
        assertThat(warningGate(car.copy(speedKmh = null, collisionWarning = FcwLevel.OFF))).isEqualTo(no(Reason.NO_VALUE))
    }

    @Test
    fun `the drive mode needs the ignition, and EV+ only takes Eco`() {
        assertThat(driveModeGate(DriveMode.SPORT, car.copy(speedKmh = 100))).isEqualTo(sent)
        assertThat(driveModeGate(DriveMode.SPORT, car.copy(ignitionOn = false))).isEqualTo(no(Reason.IGNITION_OFF))
        assertThat(driveModeGate(DriveMode.SPORT, car.copy(evPlus = true))).isEqualTo(no(Reason.ECO_ONLY))
        assertThat(driveModeGate(DriveMode.ECO, car.copy(evPlus = true, driveMode = DriveMode.NORMAL))).isEqualTo(sent)
        assertThat(driveModeGate(DriveMode.ECO, car.copy(driveMode = null))).isEqualTo(no(Reason.NO_VALUE))
    }

    @Test
    fun `the hold target needs Forced, the passenger's temperature split zones`() {
        assertThat(holdGate(car)).isEqualTo(sent)
        assertThat(holdGate(car.copy(batteryMode = BatteryMode.SMART))).isEqualTo(no(Reason.NOT_FORCED))
        assertThat(holdGate(car.copy(batteryMode = null))).isEqualTo(no(Reason.NO_VALUE))
        assertThat(passengerGate(car)).isEqualTo(sent)
        assertThat(passengerGate(car.copy(sync = true))).isEqualTo(no(Reason.NOT_SPLIT))
        assertThat(passengerGate(car.copy(sync = null))).isEqualTo(no(Reason.NO_VALUE))
    }

    @Test
    fun `a step stops at the end of the range and never turns back`() {
        assertThat(stepped(22, 1, TEMP_RANGE)).isEqualTo(23)
        assertThat(stepped(30, 1, TEMP_RANGE)).isNull()
        assertThat(stepped(31, 1, TEMP_RANGE)).isNull() // HI
        assertThat(stepped(31, -1, TEMP_RANGE)).isEqualTo(30)
        assertThat(stepped(15, 1, TEMP_RANGE)).isEqualTo(16) // LO
        assertThat(stepped(0, 1, FAN_RANGE)).isEqualTo(1) // off
        assertThat(stepped(0, -1, FAN_RANGE)).isNull()
    }
}
