package com.carlosrpg.cardeck.car

import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.ClimateSwitch
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.Gear
import app.jconfig.carbus.carinfo.RegenLevel
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/** In real time, as the timings are part of what is tested; waits are for a condition, because a CI machine can be slow. */
class CarRepositoryTest {
    /** Notes what is read and written. A write in [deaf] is not taken by the car. */
    private class Bus(val car: MockCar = MockCar()) : CarBus by car {
        val sent = CopyOnWriteArrayList<List<Int>>()
        val read = CopyOnWriteArrayList<Int>()
        @Volatile var deaf = false
        @Volatile var connected = true
        @Volatile var clock = 0L
        /** Raised by a climate write, as the car may do. */
        @Volatile var raisesPanel = false
        @Volatile var panel = 0
        /** What the car says now; null: no answer. */
        @Volatile var gear: Gear? = Gear.D

        override fun isServiceConnected() = connected

        override fun sendItemValue(module: Int, id: Int, value: Int) {
            sent += listOf(module, id, value)
            if (module == HVAC && id == PANEL) panel = if (value == 1) 1 else 0 else if (module == HVAC && raisesPanel) panel = 1
            if (!deaf) car.sendItemValue(module, id, value)
        }

        override fun sendItemValues(module: Int, id: Int, values: IntArray) {
            sent += listOf(module, id) + values.toList()
            if (!deaf) car.sendItemValues(module, id, values)
        }

        override fun getItemValueOrNull(module: Int, id: Int): Int? {
            if (module == HVAC && id == PANEL) return panel
            read += module * 1000 + id
            if (module == Item.GEAR.module && id == Item.GEAR.id) return GEARS[gear]
            return car.getItemValueOrNull(module, id)
        }

        fun reads(item: Item) = read.count { it == item.module * 1000 + item.id }
        fun sentTo(id: Int) = sent.filter { it[0] == HVAC && it[1] == id }.map { it[2] }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bus = Bus()
    private var hides = 0
    @Volatile private var lastGear = Gear.D
    private val repo = CarRepository(bus, scope, { lastGear }, { hides++ }, { System.nanoTime() / 1_000_000 + bus.clock })

    @AfterEach
    fun stop() = scope.cancel()

    private fun show(vararg groups: CarGroup): Job = scope.launch { repo.watch(*groups).collect {} }

    private suspend fun until(what: (CarState) -> Boolean) = withTimeout(10_000) { repo.state.first(what) }

    @Test
    fun `the recorder's look takes its turn, and says nothing without the car`(): Unit = runBlocking {
        val holds = CompletableDeferred<Unit>()
        val first = async(Dispatchers.Default) { repo.look { runBlocking { holds.await() }; 1 } }
        delay(50)
        val second = async(Dispatchers.Default) { repo.look { it.getItemValueOrNull(Item.SPEED.module, Item.SPEED.id) ?: -1 } }
        delay(50)
        assertThat(bus.reads(Item.SPEED)).isEqualTo(0)
        holds.complete(Unit)
        assertThat(first.await()).isEqualTo(1)
        assertThat(second.await()).isNotNull()
        assertThat(bus.reads(Item.SPEED)).isEqualTo(1)
        bus.connected = false
        assertThat(repo.look { 1 }).isNull()
    }

    private suspend fun quiet() = delay(CarRepository.DEBOUNCE_MS + CarRepository.SETTLE_MS + CarRepository.PANEL_WATCH_MS)

    @Test
    fun `only what is shown is read, and nothing once it is gone`() = runBlocking {
        delay(200)
        assertThat(bus.read).isEmpty()
        val strip = show(CarGroup.OUTSIDE)
        val card = show(CarGroup.OUTSIDE, CarGroup.MODES)
        val s = until { it.regen != null && it.gear == Gear.D }
        assertThat(s.outsideTempC).isEqualTo(14)
        assertThat(s.batterySoc).isNull()
        assertThat(bus.reads(Item.SOC)).isEqualTo(0)

        card.cancelAndJoin()
        delay(200)
        val modes = bus.reads(Item.REGEN)
        val outside = bus.reads(Item.OUTSIDE)
        delay(CarRepository.POLL_MS + 300)
        assertThat(bus.reads(Item.REGEN)).isEqualTo(modes)
        assertThat(bus.reads(Item.OUTSIDE)).isGreaterThan(outside)

        strip.cancelAndJoin()
        delay(200)
        val all = bus.read.size
        delay(CarRepository.POLL_MS + 300)
        assertThat(bus.read).hasSize(all)
    }

    @Test
    fun `nothing is written without a tap - at start, when shown again, on reconnect`() = runBlocking {
        bus.connected = false
        val everything = CarGroup.entries.toTypedArray()
        val first = show(*everything)
        delay(300)
        // Before the car's service connects a 0 would decode as regeneration High.
        assertThat(repo.state.value.copy(gear = Gear.UNKNOWN)).isEqualTo(CarState())
        bus.connected = true
        until { it.regen != null }
        first.cancelAndJoin()
        show(*everything)
        delay(CarRepository.POLL_MS + 300)
        bus.car.silent = true
        until { it.regen == null }
        bus.car.silent = false
        until { it.regen != null }
        assertThat(bus.sent).isEmpty()
    }

    @Test
    fun `a tap refused by the disconnected car is not sent when it comes back`() = runBlocking {
        show(CarGroup.MODES, CarGroup.CLIMATE)
        until { it.regen != null }
        repo.stepTemp(1)
        bus.connected = false
        assertThat(repo.setRegen(RegenLevel.HIGH)).isEqualTo(Verdict.Refused(Reason.NOT_CONNECTED))
        delay(CarRepository.DEBOUNCE_MS + 300)
        bus.connected = true
        delay(CarRepository.POLL_MS + CarRepository.ANSWER_MS)
        assertThat(bus.sent).isEmpty()
        assertThat(repo.state.value.cabinTempC).isEqualTo(22)
    }

    @Test
    fun `taps on a stepper add up and go out as single steps on the set item`() = runBlocking {
        show(CarGroup.CLIMATE)
        until { it.fanLevel != null }
        repeat(5) { repo.stepTemp(1) }
        repeat(2) { repo.stepTemp(-1) }
        repo.setFan(5)
        // At once, before the car knows.
        assertThat(repo.state.value.cabinTempC).isEqualTo(25)
        assertThat(repo.state.value.fanLevel).isEqualTo(5)
        assertThat(bus.sent).isEmpty()
        quiet()
        assertThat(bus.sentTo(76)).containsExactly(8, 9, 10).inOrder()
        // 77 sets the level quietly; a write on 12, where it is read, raises the car's panel.
        assertThat(bus.sentTo(77)).containsExactly(4, 5).inOrder()
        assertThat(bus.sentTo(12)).isEmpty()
        assertThat(repo.state.value.cabinTempC).isEqualTo(25)
    }

    @Test
    fun `the asked value shows until the car answers or the time is up`() = runBlocking {
        show(CarGroup.MODES)
        until { it.regen != null }
        assertThat(repo.setRegen(RegenLevel.HIGH)).isEqualTo(Verdict.Allowed())
        until { it.regen == RegenLevel.HIGH }

        bus.deaf = true
        assertThat(repo.setRegen(RegenLevel.LOW)).isEqualTo(Verdict.Allowed())
        assertThat(repo.state.value.regen).isEqualTo(RegenLevel.LOW)
        delay(CarRepository.POLL_MS + 300)
        assertThat(repo.state.value.regen).isEqualTo(RegenLevel.LOW)
        until { it.regen == RegenLevel.HIGH }
        assertThat(bus.sent).hasSize(2)
    }

    @Test
    fun `a gate is checked against the car as it is now, not the last poll`() = runBlocking {
        show(CarGroup.ASSIST, CarGroup.DRIVE)
        until { it.aeb == true }
        bus.car.setSpeed(60)
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Refused(Reason.TOO_FAST))
        bus.car.setSpeed(9)
        bus.car.setIgnition(false)
        assertThat(repo.setAssist(Assist.LANE, on = true)).isEqualTo(Verdict.Refused(Reason.IGNITION_OFF))
        bus.car.setIgnition(true)
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Confirm)
        // A double tap, and one that starts the pause again.
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Confirm)
        bus.clock += CONFIRM_MS + 1
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Confirm)
        assertThat(bus.sent).isEmpty()
        bus.clock += SecondTap.PAUSE_MS
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Allowed())
        assertThat(repo.state.value.aeb).isFalse()
        assertThat(bus.sent).containsExactly(listOf(Item.AEB.module, Item.AEB.id, 2))
        bus.car.silent = true
        assertThat(repo.setAssist(Assist.AEB, on = true)).isEqualTo(Verdict.Refused(Reason.NO_VALUE))
    }

    @Test
    fun `a question that is no longer on the screen does not count as a first tap`() = runBlocking {
        bus.car.put(Item.LANE, 1)
        bus.gear = Gear.P
        show(CarGroup.ASSIST, CarGroup.DRIVE)
        until { it.aeb == true && it.laneKeep == true && it.collisionWarning != null }
        val gone: List<suspend () -> Any?> = listOf(
            { repo.cycleCollisionWarning() }, { repo.setAssist(Assist.AUTO_HOLD, on = true) }, { repo.forgetQuestion() },
        )
        for (assist in listOf(Assist.AEB, Assist.LANE)) for (other in gone) {
            assertThat(repo.setAssist(assist, on = false)).isEqualTo(Verdict.Confirm)
            other()
            bus.clock += SecondTap.PAUSE_MS
            assertThat(repo.setAssist(assist, on = false)).isEqualTo(Verdict.Confirm)
            bus.clock += CONFIRM_MS + 1
        }
        // Nor does the question of the one confirm the other.
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Confirm)
        bus.clock += SecondTap.PAUSE_MS
        assertThat(repo.setAssist(Assist.LANE, on = false)).isEqualTo(Verdict.Confirm)
        bus.clock += SecondTap.PAUSE_MS
        assertThat(repo.setAssist(Assist.AEB, on = false)).isEqualTo(Verdict.Confirm)
        val off = listOf(Item.AEB, Item.LANE).map { listOf(it.module, it.id, 2) }
        assertThat(bus.sent.filter { it in off }).isEmpty()
    }

    /** Taps "off" and then again as a driver would. */
    private suspend fun switchOff(assist: Assist): Verdict {
        val first = repo.setAssist(assist, on = false)
        if (first != Verdict.Confirm) return first
        bus.clock += SecondTap.PAUSE_MS
        return repo.setAssist(assist, on = false)
    }

    @Test
    fun `no speed on the display - only a P read at the tap lets braking and the warning be switched`() = runBlocking {
        // As in motion when item 119 fails: a single 0, and the other item at 0.
        bus.car.put(Item.DISPLAY_SPEED, 0)
        // What CarSignals said last was P: it is in the state, and must not count.
        lastGear = Gear.P
        show(CarGroup.ASSIST, CarGroup.DRIVE)
        until { it.gear == Gear.P && it.aeb == true && it.speedKmh == 0 }
        val refused = Verdict.Refused(Reason.NOT_PARKED)
        listOf(Gear.D, Gear.R, Gear.N, null).forEach { gear ->
            bus.gear = gear
            bus.car.put(Item.AEB, 1)
            assertThat(switchOff(Assist.AEB)).isEqualTo(refused)
            bus.car.put(Item.AEB, 2)
            assertThat(repo.setAssist(Assist.AEB, on = true)).isEqualTo(refused)
        }
        assertThat(bus.sent).isEmpty()
        // Standard, Far, and round to Near instead of Off.
        assertThat(repo.cycleCollisionWarning()).isEqualTo(Verdict.Allowed())
        until { it.collisionWarning == FcwLevel.FAR }
        delay(CarRepository.SETTLE_MS + 300)
        assertThat(repo.cycleCollisionWarning()).isEqualTo(Verdict.Allowed(Reason.NOT_PARKED))
        assertThat(bus.sent.map { it.drop(1) }).containsExactly(listOf(36, 1, 3), listOf(36, 1, 2)).inOrder()

        bus.gear = Gear.P
        bus.car.put(Item.AEB, 1)
        assertThat(switchOff(Assist.AEB)).isEqualTo(Verdict.Allowed())
    }

    @Test
    fun `an asked value does not hide that the car gives none`() = runBlocking {
        show(CarGroup.MODES)
        until { it.regen != null }
        bus.deaf = true
        assertThat(repo.setRegen(RegenLevel.LOW)).isEqualTo(Verdict.Allowed())
        bus.car.silent = true
        assertThat(repo.state.value.regen).isEqualTo(RegenLevel.LOW)
        assertThat(repo.setRegen(RegenLevel.HIGH)).isEqualTo(Verdict.Refused(Reason.NO_VALUE))
        assertThat(bus.sent).hasSize(1)
    }

    @Test
    fun `the passenger's zone moves on its own item, and the switches send their own codes`() = runBlocking {
        show(CarGroup.CLIMATE)
        until { it.passengerTempC == 24 }
        repo.stepPassengerTemp(1)
        quiet()
        assertThat(bus.sentTo(78)).containsExactly(10)
        assertThat(bus.sentTo(76)).isEmpty()
        assertThat(repo.state.value.cabinTempC).isEqualTo(22)
        bus.sent.clear()
        listOf(ClimateSwitch.AUTO to 4, ClimateSwitch.SYNC to 3, ClimateSwitch.POWER to 18).forEach { (switch, id) ->
            repo.setClimate(switch, true)
            repo.setClimate(switch, false)
            assertThat(bus.sentTo(id)).containsExactly(switch.command(true), switch.command(false)).inOrder()
        }
    }

    @Test
    fun `a step is dropped when its gate refuses after the fresh read`() = runBlocking {
        show(CarGroup.CLIMATE)
        until { it.passengerTempC == 24 && it.sync == false }
        // Joined from the deck, before the car says so.
        bus.deaf = true
        assertThat(repo.stepPassengerTemp(1)).isEqualTo(Verdict.Allowed())
        repo.setClimate(ClimateSwitch.SYNC, true)
        quiet()
        assertThat(bus.sentTo(78)).isEmpty()
        assertThat(repo.state.value.passengerTempC).isEqualTo(24)
        until { it.sync == false }

        // Joined on the car's own panel since the last poll.
        assertThat(repo.stepPassengerTemp(1)).isEqualTo(Verdict.Allowed())
        bus.car.put(Item.SYNC, ClimateSwitch.SYNC.command(true))
        quiet()
        assertThat(bus.sentTo(78)).isEmpty()

        // The value is gone.
        assertThat(repo.stepTemp(1)).isEqualTo(Verdict.Allowed())
        bus.car.silent = true
        quiet()
        assertThat(bus.sentTo(76)).isEmpty()
        assertThat(repo.state.value.cabinTempC).isNull()
    }

    @Test
    fun `every other control writes its own command and reads back`() = runBlocking {
        show(CarGroup.CLIMATE, CarGroup.MODES, CarGroup.ASSIST)
        until { it.acOn == true && it.driveMode != null && it.autoHold != null }
        repo.setClimate(ClimateSwitch.AC, false)
        repo.setClimate(ClimateSwitch.RECIRCULATION, true)
        repo.setDefrost(true)
        repo.setDriveMode(DriveMode.SPORT)
        repo.setHoldTarget(95)
        repo.setBatteryMode(BatteryMode.SMART)
        repo.setAssist(Assist.AUTO_HOLD, on = false)
        repo.cycleCollisionWarning()
        assertThat(bus.sent.map { it.drop(1) }).containsExactly(
            listOf(1, 2), listOf(8, 1), listOf(24, 1), listOf(4, 2), listOf(92, 80), listOf(55, 2), listOf(153, 2), listOf(36, 1, 3),
        ).inOrder()
        delay(CarRepository.ANSWER_MS + 500)
        val s = repo.state.value
        assertThat(listOf(s.acOn, s.recirculation, s.defrost, s.autoHold)).containsExactly(false, true, true, false).inOrder()
        assertThat(s.driveMode).isEqualTo(DriveMode.SPORT)
        assertThat(s.holdTarget).isEqualTo(80)
        assertThat(s.batteryMode).isEqualTo(BatteryMode.SMART)
    }

    @Test
    fun `a panel the write raised is closed, one the driver had open is not`() = runBlocking {
        show(CarGroup.CLIMATE)
        until { it.acOn != null }
        bus.raisesPanel = true
        repo.setClimate(ClimateSwitch.AC, false)
        // Another write while the panel is up from the first one.
        repo.setClimate(ClimateSwitch.AUTO, true)
        delay(500)
        assertThat(bus.panel).isEqualTo(0)
        assertThat(hides).isAtLeast(1)
        assertThat(bus.sentTo(9)).contains(2)
        quiet()

        bus.sent.clear()
        bus.panel = 1
        repo.setClimate(ClimateSwitch.AC, true)
        quiet()
        assertThat(bus.panel).isEqualTo(1)
        assertThat(bus.sentTo(9)).isEmpty()
    }

    @Test
    fun `a tap that had to wait too long is dropped`() = runBlocking {
        show(CarGroup.CLIMATE)
        until { it.cabinTempC != null }
        repo.stepTemp(1)
        bus.clock = CarRepository.LATE_MS + 1
        delay(CarRepository.DEBOUNCE_MS + 500)
        assertThat(bus.sent).isEmpty()
    }

    private companion object {
        val HVAC = Item.TEMP.module
        val GEARS = (0..255).associateBy { Gear.fromCode(it) }
        const val PANEL = 9
    }
}
