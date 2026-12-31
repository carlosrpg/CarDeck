package com.carlosrpg.cardeck.shell.lab

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.ClimateSwitch
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.RegenLevel
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.Assist
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.DriveMode
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.car.MockCar
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.car.label
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Words
import kotlinx.coroutines.launch

/** Everything the deck reads from the car, to hold against its own display. One screen, for one photo. Only reads. */
@Composable
internal fun CarValues(car: CarRepository) = Column(verticalArrangement = spacedBy(3.dp)) {
    val state = car.shown(*CarGroup.entries.toTypedArray())
    val raw by car.raw.collectAsStateWithLifecycle()
    Words(stringResource(R.string.car_title), size = 26, bold = true)
    Words(stringResource(R.string.car_check), size = 20)
    // R, E, H, S: the module (read-only, energy, climate, settings), then the item.
    Item.entries.forEach { item ->
        val value = text(item.value(state))?.let { "$it ${item.unit}".trim() } ?: "–"
        Line(stringResource(item.label), value, "${MODULES[item.module]}${item.id} ${raw[item]?.joinToString(" ") ?: "–"}")
    }
}

private val MODULES =
    mapOf(Item.SPEED.module to "R", Item.SOC.module to "E", Item.TEMP.module to "H", Item.AEB.module to "S")

@Composable
private fun Line(label: String, value: String, raw: String) = Row(horizontalArrangement = spacedBy(10.dp)) {
    Words(label, Modifier.weight(1f), size = 20)
    Words(value, Modifier.weight(1f), size = 20, bold = true, color = DeckTheme.colors.accentText)
    Words(raw, Modifier.weight(.7f), size = 20)
}

@Composable
private fun text(value: Any?): String? = when (value) {
    null -> null
    is Boolean -> stringResource(if (value) R.string.active else R.string.inactive)
    is DriveMode -> stringResource(value.label)
    is BatteryMode -> stringResource(value.label)
    is RegenLevel -> stringResource(value.label)
    is FcwLevel -> stringResource(value.label)
    is Double -> "%.1f".format(value)
    is List<*> -> value.map { text(it) ?: "–" }.joinToString("  ")
    else -> value.toString()
}

/** Moves the simulated car and tries every control against it, with what its gate answers. Never in the build for the car. */
@Composable
internal fun MockCarButtons(mock: MockCar, car: CarRepository) = Column(verticalArrangement = spacedBy(8.dp)) {
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf<Verdict?>(null) }
    val on = stringResource(R.string.active)
    val off = stringResource(R.string.inactive)
    val last = when (val v = said) {
        null -> "–"
        is Verdict.Allowed -> listOfNotNull(stringResource(R.string.mock_sent), v.hint?.let { stringResource(it.text) }).joinToString(": ")
        Verdict.Confirm -> stringResource(R.string.confirm_off)
        is Verdict.Refused -> stringResource(v.reason.text)
    }

    @Composable
    fun Try(text: String, action: suspend (CarState) -> Verdict) = BigButton(text) { scope.launch { said = action(car.state.value) } }

    @Composable
    fun Group(name: Int, content: @Composable () -> Unit) = Row(horizontalArrangement = spacedBy(8.dp)) {
        Words(stringResource(name), Modifier.weight(1f), size = 20)
        content()
    }

    Words(stringResource(R.string.mock_title), size = 26, bold = true)
    Row(horizontalArrangement = spacedBy(8.dp)) {
        listOf(0, 9, 10, 60).forEach { kmh -> BigButton(stringResource(R.string.mock_speed, kmh)) { mock.setSpeed(kmh) } }
    }
    Row(horizontalArrangement = spacedBy(8.dp)) {
        BigButton(stringResource(R.string.mock_ignition_on)) { mock.setIgnition(true) }
        BigButton(stringResource(R.string.mock_ignition_off)) { mock.setIgnition(false) }
    }
    Row(horizontalArrangement = spacedBy(8.dp)) {
        BigButton(stringResource(R.string.mock_silent)) { mock.silent = true }
        BigButton(stringResource(R.string.mock_answers)) { mock.silent = false }
    }
    Row(horizontalArrangement = spacedBy(8.dp)) {
        BigButton(stringResource(R.string.mock_tyre_warning)) { mock.put(Item.TYRE_WARNING, 0b0001) }
        BigButton(stringResource(R.string.mock_tyres_right)) { mock.put(Item.TYRE_WARNING, 0) }
        listOf(CabinTempSpec.LOW, CabinTempSpec.HIGH).forEach { BigButton(degrees(it)) { mock.setTemperature(it) } }
    }
    Words(last, size = 24, bold = true, color = DeckTheme.colors.accent2Text)
    listOf<Triple<Int, () -> Verdict, () -> Verdict>>(
        Triple(R.string.car_temp, { car.stepTemp(-1) }, { car.stepTemp(1) }),
        Triple(R.string.car_passenger_temp, { car.stepPassengerTemp(-1) }, { car.stepPassengerTemp(1) }),
        Triple(R.string.car_fan, { car.stepFan(-1) }, { car.stepFan(1) }),
    ).forEach { (name, less, more) ->
        Group(name) {
            Try("−") { less() }
            Try("+") { more() }
        }
    }
    mapOf(
        ClimateSwitch.POWER to Item.CLIMATE, ClimateSwitch.AC to Item.AC, ClimateSwitch.AUTO to Item.AUTO,
        ClimateSwitch.RECIRCULATION to Item.RECIRCULATION, ClimateSwitch.SYNC to Item.SYNC,
    ).forEach { (switch, item) ->
        Group(item.label) {
            Try(on) { car.setClimate(switch, true) }
            Try(off) { car.setClimate(switch, false) }
        }
    }
    Group(R.string.car_defrost) {
        Try(on) { car.setDefrost(true) }
        Try(off) { car.setDefrost(false) }
    }
    Group(R.string.car_drive_mode) { DriveMode.entries.forEach { m -> Try(stringResource(m.label)) { car.setDriveMode(m) } } }
    Group(R.string.car_battery_mode) { BatteryMode.entries.forEach { m -> Try(stringResource(m.label)) { car.setBatteryMode(m) } } }
    Group(R.string.car_regen) { RegenLevel.entries.forEach { l -> Try(stringResource(l.label)) { car.setRegen(l) } } }
    Group(R.string.car_hold_target) { listOf(30, 50, 80).forEach { p -> Try("$p%") { car.setHoldTarget(p) } } }
    Assist.entries.forEach { assist ->
        Group(assist.item.label) {
            Try(on) { car.setAssist(assist, true) }
            Try(off) { car.setAssist(assist, false) }
        }
    }
    Group(R.string.car_collision_warning) { Try("→") { car.cycleCollisionWarning() } }
}
