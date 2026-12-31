package com.carlosrpg.cardeck.car

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jconfig.carbus.carinfo.AssistIds
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.ClimatePanelSpec
import app.jconfig.carbus.carinfo.ClimateSwitch
import app.jconfig.carbus.carinfo.FanSpec
import app.jconfig.carbus.carinfo.Gear
import app.jconfig.carbus.carinfo.RegenLevel
import app.jconfig.carbus.carinfo.VDEventCarInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The car's values and controls. CarInfo has no subscribe, so values are polled, and only the groups that something shows ([watch]).
 *
 * **Every write starts from a tap or a released slider**: only the public `set`, `step` and `cycle` functions write, nothing calls
 * them on its own, and an order that could not go out within [LATE_MS] is dropped, never repeated. The one write after that is the
 * request to close the climate panel that such a write made the car open.
 *
 * [gear] is what CarSignals reads, for what is shown; a gate that needs the gear reads it again at the tap. [bus] must
 * have been started on the main thread.
 */
class CarRepository(
    private val bus: CarBus,
    private val scope: CoroutineScope,
    private val gear: () -> Gear,
    /** Hides the car's climate panel at once, before the close request reaches the car. */
    private val hideClimatePanel: () -> Unit = {},
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val gps: () -> Int? = { null },
) {
    private val _state = MutableStateFlow(CarState())

    /** What the car said last, with what was asked and not answered yet in its place. Kept fresh only for the groups being watched. */
    val state: StateFlow<CarState> = _state.asStateFlow()

    private val _raw = MutableStateFlow<Map<Item, List<Int>>>(emptyMap())

    /** As the car sent them, for the diagnostics. An item that could not be read is missing. */
    val raw: StateFlow<Map<Item, List<Int>>> = _raw.asStateFlow()

    /**
     * One turn on the bus at a time, because writes racing each other (or a poll) can be lost. Only among this class's own calls:
     * CarSignals reads the gear outside it, and a read given up after [READ_TIMEOUT_MS] may still be running.
     */
    private val mutex = Mutex()

    /** Guards the fields below; never held during a bus call. */
    private val lock = Any()
    private var car = CarState()
    private val asked = LinkedHashMap<Control, (CarState) -> CarState>()
    private val waiting = HashMap<Control, Job>()
    private val readAt = HashMap<CarGroup, Long>()
    private val secondTap = SecondTap()

    /** One entry for each watcher. */
    private val wanted = MutableStateFlow<List<CarGroup>>(emptyList())

    /** A read that timed out may still be blocked in the car's service: wait on it, don't stack more. */
    private var reading: Job? = null

    private var panelWatch: Job? = null
    private var panelUntil = 0L

    private enum class Control {
        TEMP, PASSENGER_TEMP, FAN, POWER, AC, AUTO, RECIRCULATION, SYNC, DEFROST, DRIVE_MODE, BATTERY_MODE, HOLD, REGEN, AEB, AUTO_HOLD,
        LANE, WARNING,
    }

    /** [shown] puts the asked value in a state; a state it does not change has the value already. */
    private class Order(
        val control: Control, val group: CarGroup, val module: Int, val id: Int, vararg val values: Int, val shown: (CarState) -> CarState,
    )

    init {
        scope.launch(Dispatchers.IO) {
            wanted.map { it.toSet() }.distinctUntilChanged().collectLatest { groups ->
                if (groups.isEmpty()) return@collectLatest
                coroutineScope {
                    // Apart from the reads: one that never returns must not leave old values on the screen.
                    launch {
                        while (true) {
                            tend(groups)
                            delay(GEAR_MS)
                        }
                    }
                    // The cards of a layout come one by one.
                    delay(GATHER_MS)
                    while (true) {
                        refresh(groups)
                        delay(POLL_MS)
                    }
                }
            }
        }
    }

    /** The state, with [groups] read every two seconds for as long as it is collected. A composable uses [shown]. */
    fun watch(vararg groups: CarGroup): Flow<CarState> = flow {
        wanted.update { it + groups }
        try {
            emitAll(state)
        } finally {
            wanted.update { all -> groups.fold(all) { rest, group -> rest - group } }
        }
    }

    // Climate. The car's own panel applies no gate to any of it.

    /** Taps in a row add up, and only the last value is gone to. At the end of the range nothing happens. */
    fun stepTemp(by: Int) = temperature.step(by)
    fun setTemp(celsius: Int) = temperature.moveTo(celsius)

    /** Only while the zones are split. */
    fun stepPassengerTemp(by: Int) = passengerTemperature.step(by)
    fun setPassengerTemp(celsius: Int) = passengerTemperature.moveTo(celsius)

    fun stepFan(by: Int) = fan.step(by)
    fun setFan(level: Int) = fan.moveTo(level)

    /**
     * AUTO off may not last: on most configurations the car's own panel never sends it, and automatic mode ends when the fan is set by
     * hand. The switch then goes back to on after [ANSWER_MS].
     */
    suspend fun setClimate(switch: ClimateSwitch, on: Boolean): Verdict {
        val (control, item) = when (switch) {
            ClimateSwitch.POWER -> Control.POWER to Item.CLIMATE
            ClimateSwitch.AC -> Control.AC to Item.AC
            ClimateSwitch.AUTO -> Control.AUTO to Item.AUTO
            ClimateSwitch.RECIRCULATION -> Control.RECIRCULATION to Item.RECIRCULATION
            ClimateSwitch.SYNC -> Control.SYNC to Item.SYNC
        }
        return tap(CarGroup.CLIMATE, gate = { openGate(item.value(it)) }) {
            Order(control, CarGroup.CLIMATE, HVAC, item.id, switch.command(on)) {
                when (switch) {
                    ClimateSwitch.POWER -> it.copy(climateOn = on)
                    ClimateSwitch.AC -> it.copy(acOn = on)
                    ClimateSwitch.AUTO -> it.copy(autoClimate = on)
                    ClimateSwitch.RECIRCULATION -> it.copy(recirculation = on)
                    ClimateSwitch.SYNC -> it.copy(sync = on)
                }
            }
        }
    }

    /** The windscreen's. Not yet seen on the car: item and codes are those of the stock climate panel. */
    suspend fun setDefrost(on: Boolean) = tap(CarGroup.CLIMATE, gate = { openGate(it.defrost) }) {
        Order(Control.DEFROST, CarGroup.CLIMATE, HVAC, Item.DEFROST.id, if (on) 1 else 2) { it.copy(defrost = on) }
    }

    // Car mode

    /**
     * **The car probably covers the deck after this one** (not yet seen on the car): its settings app answers any
     * change of the mode with a full-screen picker, which closes after 5 s without a touch. So offer the modes side by side, not as a
     * button that cycles: the picker would be over it at the first tap.
     */
    suspend fun setDriveMode(mode: DriveMode) = tap(CarGroup.MODES, CarGroup.DRIVE, gate = { driveModeGate(mode, it) }) {
        Order(Control.DRIVE_MODE, CarGroup.MODES, ENERGY, Item.DRIVE_MODE.id, mode.code) { it.copy(driveModeCode = mode.code) }
    }

    // Regeneration and battery mode are writable while driving; the stock settings does not gate them.
    suspend fun setRegen(level: RegenLevel) = tap(CarGroup.MODES, gate = { openGate(it.regen) }) {
        Order(Control.REGEN, CarGroup.MODES, ENERGY, Item.REGEN.id, level.command) { it.copy(regen = level) }
    }

    suspend fun setBatteryMode(mode: BatteryMode) = tap(CarGroup.MODES, gate = { openGate(it.batteryMode) }) {
        Order(Control.BATTERY_MODE, CarGroup.MODES, ENERGY, Item.BATTERY_MODE.id, mode.command) { it.copy(batteryMode = mode) }
    }

    /** From the release of the slider, not from each step of it. */
    suspend fun setHoldTarget(percent: Int): Verdict {
        val target = percent.coerceIn(HOLD_RANGE)
        return tap(CarGroup.MODES, gate = ::holdGate) {
            Order(Control.HOLD, CarGroup.MODES, ENERGY, Item.HOLD_TARGET.id, target) { it.copy(holdTarget = target) }
        }
    }

    // Driving aids

    /** [Verdict.Confirm]: say "tap again"; the same call from that tap goes through. What counts as a second tap is decided here. */
    suspend fun setAssist(assist: Assist, on: Boolean): Verdict {
        val at = now()
        val gate = { car: CarState -> assistGate(assist, on, secondTap.confirms(assist, at), car) }
        val verdict = tap(CarGroup.ASSIST, CarGroup.DRIVE, CarGroup.GEAR, gate = gate) {
            Order(Control.valueOf(assist.name), CarGroup.ASSIST, assist.item.module, assist.item.id, AssistIds.command(on)) {
                when (assist) {
                    Assist.AEB -> it.copy(aeb = on)
                    Assist.AUTO_HOLD -> it.copy(autoHold = on)
                    Assist.LANE -> it.copy(laneKeep = on)
                }
            }
        }
        if (verdict == Verdict.Confirm) secondTap.ask(assist, now()) else secondTap.forget()
        return verdict
    }

    suspend fun cycleCollisionWarning(): Verdict {
        val verdict = tap(CarGroup.ASSIST, CarGroup.DRIVE, CarGroup.GEAR, gate = ::warningGate) { seen ->
            val next = warningAfter(seen)
            val item = Item.COLLISION_WARNING
            Order(Control.WARNING, CarGroup.ASSIST, item.module, item.id, *next.command(seen.collisionWarning)) {
                it.copy(collisionWarning = next)
            }
        }
        // Its answer takes the place of the question on the card.
        forgetQuestion()
        return verdict
    }

    /** "Tap again" can no longer be seen: the next tap has to ask again. */
    fun forgetQuestion() = secondTap.forget()

    // How

    /**
     * Checks [gate] against a read made now, not the last poll, and writes in the same turn on the bus. The gate must pass twice: on
     * what the car said, because an asked value would hide a failed read, and with what was asked and not answered yet, which [order]
     * goes on from.
     */
    private suspend fun tap(vararg groups: CarGroup, gate: (CarState) -> Verdict, order: (CarState) -> Order): Verdict {
        val at = now()
        // In the app's scope: a card that goes away must not cut it in half.
        return scope.async(Dispatchers.IO) {
            mutex.withLock {
                val read = read(groups.toSet()) ?: return@withLock Verdict.Refused(Reason.NOT_CONNECTED)
                val seen = synchronized(lock) { withAsked(read) }
                val verdict = gate(read).let { if (it is Verdict.Allowed) gate(seen) else it }
                if (verdict !is Verdict.Allowed) return@withLock verdict
                val o = order(seen)
                if (!write(at, o.module, o.id, *o.values)) return@withLock Verdict.Refused(Reason.NOT_CONNECTED)
                publish { asked[o.control] = o.shown }
                val answer = scope.launch(Dispatchers.IO) { awaitAnswer(o.control, o.group, o.shown) }
                synchronized(lock) { waiting.put(o.control, answer) }?.cancel()
                verdict
            }
        }.await()
    }

    /** Reads until the car says what was asked, or for [ANSWER_MS]; then the real value shows again. */
    private suspend fun awaitAnswer(control: Control, group: CarGroup, shown: (CarState) -> CarState) {
        withTimeoutOrNull(ANSWER_MS) {
            do {
                delay(SETTLE_MS)
                refresh(setOf(group))
            } while (synchronized(lock) { shown(car) != car })
        }
        drop(control, shown)
    }

    /** The car's own value shows again, unless another tap has asked for something else meanwhile. */
    private fun drop(control: Control, shown: (CarState) -> CarState) = publish { if (asked[control] === shown) asked -= control }

    private val temperature =
        Mover(Control.TEMP, CabinTempSpec.ITEM_WRITE, TEMP_RANGE, CabinTempSpec::toRaw, { it.cabinTempC }) { copy(cabinTempC = it) }
    private val passengerTemperature = Mover(
        Control.PASSENGER_TEMP, CabinTempSpec.ITEM_PASSENGER_WRITE, TEMP_RANGE, CabinTempSpec::toRaw, { it.passengerTempC },
        ::passengerGate,
    ) { copy(passengerTempC = it) }

    // The fan's set item, not the one it is read from: a write there raises the car's panel.
    private val fan = Mover(Control.FAN, FanSpec.ITEM_WRITE, FAN_RANGE, { it }, { it.fanLevel }) { copy(fanLevel = it) }

    /**
     * Takes one climate value to a target the way the car's own controls and the other apps that change it quietly do: one step for
     * each command. A jump of several steps in one command is what makes the car raise its own full-screen climate panel.
     *
     * A new target only starts moving once it has held still for [DEBOUNCE_MS], so a series of taps never queues up stale steps.
     */
    private inner class Mover(
        private val control: Control, private val item: Int, private val range: IntRange, private val raw: (Int) -> Int,
        private val value: (CarState) -> Int?, private val gate: (CarState) -> Verdict = { openGate(value(it)) },
        private val with: CarState.(Int) -> CarState,
    ) {
        /** The last step sent and when: the car takes a moment to read it back. */
        @Volatile private var sent: Pair<Int, Long>? = null

        fun step(by: Int): Verdict {
            val shown = value(state.value) ?: return Verdict.Refused(Reason.NO_VALUE)
            // At the end nothing moves, but the gate still answers.
            return moveTo(stepped(shown, by, range) ?: return atTap())
        }

        /** Before anything is read: only a first answer, for the driver. An asked value must not hide that the car has none. */
        private fun atTap() = synchronized(lock) { if (value(car) == null) Verdict.Refused(Reason.NO_VALUE) else gate(state.value) }

        /** On what the car said last, and with what was asked meanwhile: zones that are joined either way take no passenger value. */
        private fun mayMove() = synchronized(lock) { gate(car) is Verdict.Allowed && gate(state.value) is Verdict.Allowed }

        fun moveTo(target: Int): Verdict {
            val verdict = atTap()
            val goal = target.coerceIn(range)
            if (verdict !is Verdict.Allowed || goal == value(state.value)) return verdict
            val at = now()
            val shown = { s: CarState -> s.with(goal) }
            publish { asked[control] = shown }
            val move = scope.launch(Dispatchers.IO) {
                delay(DEBOUNCE_MS)
                // Each move starts from the car's own reading, so a turn of the car's knob is not overwritten from a stale value.
                refresh(setOf(CarGroup.CLIMATE))
                var current = sent?.takeIf { now() - it.second < SENT_MS }?.first ?: synchronized(lock) { value(car) }
                while (current != null && current != goal) {
                    val next = if (goal > current) current + 1 else current - 1
                    current = mutex.withLock {
                        if (mayMove() && write(at, HVAC, item, raw(next))) next.also { sent = it to now() } else null
                    }
                    delay(STEP_MS)
                }
                if (current == null) drop(control, shown) else awaitAnswer(control, CarGroup.CLIMATE, shown)
            }
            synchronized(lock) { waiting.put(control, move) }?.cancel()
            return verdict
        }
    }

    private suspend fun refresh(groups: Set<CarGroup>) = mutex.withLock { read(groups) }

    /** With [mutex] held. What the car said, or null when it did not answer: its values are then empty, not old. */
    private suspend fun read(groups: Set<CarGroup>): CarState? {
        val items = Item.entries.filter { it.group in groups }
        // Before the vendor proxy connects every read returns 0, and 0 is a valid status for several items.
        val values = if (bus.isServiceConnected()) readItems(items) else null
        val at = now()
        _raw.update { it - items.toSet() + values.orEmpty() }
        // Taken in the same breath: tend() may put the last known gear back at any time.
        val seen = synchronized(lock) {
            publish {
                car = decode(car, values.orEmpty(), groups).copy(gpsSpeedKmh = gps())
                groups.forEach { readAt[it] = at }
            }
            car
        }
        return seen.takeIf { values != null }
    }

    /**
     * The trip recorder's own look at the car, in its turn on the bus: it needs values that nothing shows, also while the deck is closed.
     * [read] only reads. Null: the car does not answer.
     */
    suspend fun <T : Any> look(read: (CarBus) -> T): T? = mutex.withLock { if (bus.isServiceConnected()) answer { read(bus) } else null }

    private suspend fun readItems(items: List<Item>): Map<Item, List<Int>>? = answer {
        items.associateWith {
            if (it.bytes) bus.getItemValues(it.module, it.id).toList() else listOfNotNull(bus.getItemValueOrNull(it.module, it.id))
        }.filterValues { it.isNotEmpty() }
    }

    /** With [mutex] held. A binder call that never returns cannot be cancelled, so the read runs on its own and is abandoned after a while. */
    private suspend fun <T : Any> answer(read: () -> T): T? {
        withTimeoutOrNull(READ_TIMEOUT_MS) { reading?.join() }
        val value = if (reading?.isActive == true) null else {
            val job = scope.async(Dispatchers.IO) { read() }
            reading = job
            withTimeoutOrNull(READ_TIMEOUT_MS) { job.await() }
        }
        if (value == null) Log.w(TAG, "the car does not answer")
        return value
    }

    /** The gear, and no value at all for what has not been answered for [STALE_MS]. */
    private fun tend(groups: Set<CarGroup>) {
        val at = now()
        publish {
            val old = groups.filterTo(HashSet()) { at - (readAt[it] ?: at) > STALE_MS }
            car = decode(car, emptyMap(), old).copy(gear = gear(), gpsSpeedKmh = gps())
        }
    }

    private inline fun publish(change: () -> Unit) = synchronized(lock) {
        change()
        _state.value = withAsked(car)
    }

    /** With [lock] held. */
    private fun withAsked(car: CarState) = asked.values.fold(car) { s, shown -> shown(s) }

    /** With [mutex] held. [at]: when the driver asked. */
    private fun write(at: Long, module: Int, id: Int, vararg values: Int): Boolean {
        if (!bus.isServiceConnected() || now() - at > LATE_MS) return false
        if (module == HVAC) watchClimatePanel()
        return send(module, id, *values)
    }

    private fun send(module: Int, id: Int, vararg values: Int): Boolean = try {
        if (values.size == 1) bus.sendItemValue(module, id, values[0]) else bus.sendItemValues(module, id, values)
        true
    } catch (e: LinkageError) {
        // Vendor class mismatch on the device; the next poll shows the real state.
        Log.w(TAG, "write $module/$id", e)
        false
    }

    /**
     * Before a climate write, with [mutex] held: watches the car's "show climate panel" item until about two seconds after the last
     * one. A panel our write raised is closed again, as the stock settings app does; one the driver had open is left alone.
     */
    private fun watchClimatePanel() {
        panelUntil = now() + PANEL_WATCH_MS
        if (panelWatch != null || panelShows()) return
        panelWatch = scope.launch(Dispatchers.IO) {
            // Short polls: the sooner the panel is seen, the shorter its flash.
            while (mutex.withLock { closePanel() }) delay(PANEL_POLL_MS)
        }
    }

    /** False when the watch is over. */
    private fun closePanel(): Boolean {
        if (now() >= panelUntil) {
            panelWatch = null
            return false
        }
        if (panelShows()) {
            hideClimatePanel()
            send(HVAC, ClimatePanelSpec.ITEM_DISPLAY_ACTIVE, ClimatePanelSpec.COMMAND_CLOSE)
        }
        return true
    }

    private fun panelShows() = ClimatePanelSpec.isShowing(bus.getItemValueOrNull(HVAC, ClimatePanelSpec.ITEM_DISPLAY_ACTIVE))

    internal companion object {
        private const val TAG = "DeckCar"
        private const val ENERGY = VDEventCarInfo.MODULE_NEW_ENERGY
        private const val HVAC = VDEventCarInfo.MODULE_HVAC
        const val POLL_MS = 2_000L
        const val GEAR_MS = 500L
        const val GATHER_MS = 30L
        const val READ_TIMEOUT_MS = 5_000L

        /** Above the longest a read can take before it gives up by itself. */
        const val STALE_MS = 12_000L

        /** How old a tap may be when its write goes out. */
        const val LATE_MS = 5_000L

        /** How long the asked value is shown without the car saying the same. */
        const val ANSWER_MS = 4_000L
        const val SETTLE_MS = 400L
        const val DEBOUNCE_MS = 300L
        const val STEP_MS = 100L
        const val SENT_MS = 1_500L
        const val PANEL_WATCH_MS = 2_100L
        const val PANEL_POLL_MS = 70L
    }
}

/** The car's state for a card or a bar, with [groups] read only while it is on the screen. */
@Composable
fun CarRepository.shown(vararg groups: CarGroup): CarState =
    remember(this) { watch(*groups) }.collectAsStateWithLifecycle(remember(this) { state.value }).value
