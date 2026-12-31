package com.carlosrpg.cardeck.car

import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.Gear
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class GatesTest {
    private val sent = Verdict.Allowed()
    private fun no(reason: Reason) = Verdict.Refused(reason)
    private val car = CarState(
        speedKmh = 0, displaySpeedKmh = 0, gear = Gear.D, ignitionOn = true, aeb = true, autoHold = true, laneKeep = true,
        collisionWarning = FcwLevel.FAR, driveModeCode = DriveMode.ECO.code, evPlus = false, batteryMode = BatteryMode.FORCED, holdTarget = 50,
        passengerTempC = 22, sync = false,
    )

    @Test
    fun `emergency braking changes only below 10 km per hour, both ways`() {
        assertThat(assistGate(Assist.AEB, on = true, confirmed = false, car.copy(speedKmh = 9))).isEqualTo(sent)
        assertThat(assistGate(Assist.AEB, on = true, confirmed = false, car.copy(speedKmh = 10))).isEqualTo(no(Reason.TOO_FAST))
        assertThat(assistGate(Assist.AEB, on = false, confirmed = true, car.copy(speedKmh = 10))).isEqualTo(no(Reason.TOO_FAST))
        assertThat(assistGate(Assist.AEB, on = false, confirmed = true, car.copy(speedKmh = 10, gear = Gear.P)))
            .isEqualTo(no(Reason.TOO_FAST))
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
    }

    @Test
    fun `without the display's speed only P proves that the car is slow, whatever the other item says`() {
        Gear.entries.forEach { gear ->
            // As on the J7 in motion: item 0 says 0.
            val blind = car.copy(speedKmh = 0, displaySpeedKmh = null, gear = gear)
            val parked = gear == Gear.P
            val expected = if (parked) sent else no(Reason.NOT_PARKED)
            assertThat(assistGate(Assist.AEB, on = false, confirmed = true, blind)).isEqualTo(expected)
            assertThat(assistGate(Assist.AEB, on = true, confirmed = false, blind)).isEqualTo(expected)
            assertThat(assistGate(Assist.LANE, on = false, confirmed = true, blind)).isEqualTo(sent)
            assertThat(warningGate(blind.copy(collisionWarning = FcwLevel.OFF))).isEqualTo(expected)
            assertThat(warningGate(blind)).isEqualTo(if (parked) sent else Verdict.Allowed(Reason.NOT_PARKED))
            assertThat(warningAfter(blind)).isEqualTo(if (parked) FcwLevel.OFF else FcwLevel.NEAR)
        }
    }

    @Test
    fun `a second tap counts after a pause, for a while, and for the same thing`() {
        val tap = SecondTap()
        assertThat(tap.confirms(Assist.AEB, 1_000)).isFalse()
        tap.ask(Assist.AEB, 1_000)
        // Tapped before the question was on the screen, or as part of a double tap.
        assertThat(tap.confirms(Assist.AEB, 900)).isFalse()
        assertThat(tap.confirms(Assist.AEB, 1_000 + SecondTap.PAUSE_MS - 1)).isFalse()
        assertThat(tap.confirms(Assist.AEB, 1_000 + SecondTap.PAUSE_MS)).isTrue()
        assertThat(tap.confirms(Assist.LANE, 1_000 + SecondTap.PAUSE_MS)).isFalse()
        assertThat(tap.confirms(Assist.AEB, 1_000 + CONFIRM_MS)).isTrue()
        assertThat(tap.confirms(Assist.AEB, 1_001 + CONFIRM_MS)).isFalse()
        tap.forget()
        assertThat(tap.confirms(Assist.AEB, 1_000 + SecondTap.PAUSE_MS)).isFalse()
    }

    @Test
    fun `the drive mode needs the ignition, and does not leave Eco in EV+`() {
        // Snow, mud, off-road, sand: not offered, but there is a way back.
        (3..7).forEach { code ->
            DriveMode.entries.forEach { assertThat(driveModeGate(it, car.copy(driveModeCode = code, evPlus = true))).isEqualTo(sent) }
        }
        assertThat(driveModeGate(DriveMode.SPORT, car.copy(speedKmh = 100))).isEqualTo(sent)
        assertThat(driveModeGate(DriveMode.SPORT, car.copy(ignitionOn = false))).isEqualTo(no(Reason.IGNITION_OFF))
        assertThat(driveModeGate(DriveMode.SPORT, car.copy(evPlus = true))).isEqualTo(no(Reason.ECO_ONLY))
        assertThat(driveModeGate(DriveMode.ECO, car.copy(evPlus = true, driveModeCode = 1))).isEqualTo(sent)
        assertThat(driveModeGate(DriveMode.ECO, car.copy(driveModeCode = null))).isEqualTo(no(Reason.NO_VALUE))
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

    @Test
    fun `the GPS can refuse, never allow`() {
        assertThat(assistGate(Assist.AEB, on = true, confirmed = false, car.copy(gpsSpeedKmh = 10))).isEqualTo(no(Reason.TOO_FAST))
        assertThat(assistGate(Assist.AEB, on = true, confirmed = false, car.copy(gpsSpeedKmh = 9))).isEqualTo(sent)
        val fast = car.copy(speedKmh = 60, displaySpeedKmh = 60)
        val unknown = car.copy(speedKmh = null, displaySpeedKmh = null)
        for (gps in listOf(null, 0, 5)) {
            assertThat(assistGate(Assist.AEB, on = true, confirmed = false, fast.copy(gpsSpeedKmh = gps))).isEqualTo(no(Reason.TOO_FAST))
            assertThat(assistGate(Assist.AEB, on = true, confirmed = false, unknown.copy(gpsSpeedKmh = gps)))
                .isEqualTo(no(Reason.NOT_PARKED))
        }
        assertThat(warningAfter(car.copy(gpsSpeedKmh = 60))).isEqualTo(FcwLevel.NEAR)
    }

    @Test
    fun `an old GPS speed and the wandering of a car that stands count for nothing`() {
        assertThat(gpsKmh(40, 1_000)).isEqualTo(40)
        assertThat(gpsKmh(40, 6_000)).isNull()
        assertThat(gpsKmh(40, -1)).isNull()
        assertThat(gpsKmh(4, 0)).isNull()
    }
}
