package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jconfig.carbus.carinfo.ClimateSwitch
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.FAN_RANGE
import com.carlosrpg.cardeck.car.TEMP_RANGE
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Gauge
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Words

/** A value of the climate on its scale, with less and more under it: the same for each temperature and for the fan. */
private class Dial(
    val label: Int, val name: Int, val value: Int?, val range: IntRange, val text: (Int) -> String, val step: (Int) -> Verdict,
)

private class Switch(val icon: DeckIcon, val label: Int, val on: Boolean?, val set: suspend (Boolean) -> Verdict)

/**
 * The narrowest card has the temperature, and the fan's level in words. Then come the fan, the switches, and the passenger's temperature
 * while the zones are apart.
 */
@Composable
internal fun ClimateCard(actions: CardActions) = DeckCard(Modifier.fillMaxSize(), BuiltinCard.CLIMATE) {
    val repo = actions.car
    val car = repo.shown(CarGroup.CLIMATE)
    val raw by repo.raw.collectAsStateWithLifecycle()
    val answers = rememberAnswers()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val switches = switches(actions, car, climateReads(car, raw))
        val across = if (maxWidth < 300.dp) 3 else switches.size
        val under = maxHeight >= 200.dp + SWITCH * ((switches.size + across - 1) / across)
        val beside = !under && maxWidth >= 440.dp
        // Also while the car does not say: a dial would come and go with its answers.
        val apart = car.sync != true && (under && maxWidth >= 330.dp || maxWidth >= 600.dp)
        val driver = Dial(
            if (apart) R.string.climate_driver else R.string.card_climate, R.string.label_temperature, car.cabinTempC, TEMP_RANGE,
            ::degrees, repo::stepTemp,
        )
        val passenger = Dial(
            R.string.climate_passenger, R.string.climate_passenger_temp, car.passengerTempC, TEMP_RANGE, ::degrees, repo::stepPassengerTemp,
        )
        val fan = Dial(R.string.car_fan, R.string.label_fan, car.fanLevel, FAN_RANGE, Int::toString, repo::stepFan)
        val dials = if (maxWidth < 300.dp) listOf(driver) else listOfNotNull(driver, passenger.takeIf { apart }, fan)
        Column(Modifier.fillMaxSize(), spacedBy(12.dp)) {
            Row(Modifier.weight(1f), spacedBy(12.dp)) {
                val mine = @Composable {
                    dials.toDriver(actions).forEach { dial ->
                        // Three gauges side by side are too small for what the driver looks for.
                        if (under && dial === fan) return@forEach Level(fan, answers, Modifier.width(76.dp).fillMaxHeight())
                        val level = if (dials.size == 1) car.fanLevel?.let { stringResource(R.string.climate_fan, it) } else null
                        DialView(dial, level, answers, Modifier.weight(1f).fillMaxHeight())
                    }
                }
                val others = @Composable {
                    if (beside) Column(Modifier.width(160.dp).fillMaxHeight(), spacedBy(8.dp)) {
                        switches.chunked(2).forEach { SwitchRow(it, actions, answers, Modifier.weight(1f)) }
                    }
                }
                if (actions.driver == DriverSide.LEFT) mine() else others()
                if (actions.driver == DriverSide.LEFT) others() else mine()
            }
            if (under) switches.chunked(across).forEach { SwitchRow(it, actions, answers, Modifier.height(SWITCH - 12.dp)) }
        }
    }
}

/** With the space over it. */
private val SWITCH = 76.dp

/** The first is on the driver's side. */
internal fun <T> List<T>.toDriver(actions: CardActions) = if (actions.driver == DriverSide.LEFT) this else reversed()

/** [power]: whether the whole system is on. */
private fun switches(actions: CardActions, car: CarState, power: Boolean?): List<Switch> {
    fun of(icon: DeckIcon, label: Int, on: Boolean?, which: ClimateSwitch) = Switch(icon, label, on) { actions.car.setClimate(which, it) }
    return listOf(
        of(DeckIcon.POWER, R.string.climate_power, power, ClimateSwitch.POWER),
        of(DeckIcon.AC, R.string.car_ac, car.acOn, ClimateSwitch.AC),
        of(DeckIcon.AUTO, R.string.climate_auto, car.autoClimate, ClimateSwitch.AUTO),
        of(DeckIcon.ZONES, R.string.climate_sync, car.sync, ClimateSwitch.SYNC),
        Switch(DeckIcon.DEFROST, R.string.climate_defrost, car.defrost, actions.car::setDefrost),
        of(DeckIcon.RECIRCULATION, R.string.climate_recirculation, car.recirculation, ClimateSwitch.RECIRCULATION),
    )
}

@Composable
private fun SwitchRow(row: List<Switch>, actions: CardActions, answers: Answers, modifier: Modifier) =
    Answering(answers, *row.map { it.label }.toIntArray(), modifier = modifier.fillMaxWidth()) { place ->
        val unavailable = stringResource(R.string.unavailable)
        val texts = row.map { stringResource(it.label) }
        // All six in one row have 54 each on a card half as wide as the screen, and their names need 45 of it.
        // A finger may also land in the gap: the nearest button takes it.
        val usual = LocalViewConfiguration.current
        val touch = remember(usual) {
            object : ViewConfiguration by usual {
                override val minimumTouchTargetSize = DpSize(58.dp, 58.dp)
            }
        }
        CompositionLocalProvider(LocalViewConfiguration provides touch) {
            Row(place, spacedBy(if (row.size > 3) 4.dp else 8.dp)) {
                row.toDriver(actions).forEach {
                    val button = Modifier.weight(1f).fillMaxHeight().semantics { if (it.on == null) stateDescription = unavailable }
                    RailButton(
                        it.icon, stringResource(it.label), button, it.on == true, enabled = it.on != null, onCard = true, alike = texts,
                    ) { answers.tell(it.label) { it.set(it.on != true) } }
                }
            }
        }
    }

@Composable
private fun DialView(dial: Dial, beside: String?, answers: Answers, modifier: Modifier) = Column(modifier, spacedBy(8.dp)) {
    val value = dial.value
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(8.dp)) {
        val muted = DeckTheme.colors.muted
        FittedWords(stringResource(dial.label), Modifier.weight(1f).semantics { heading() }, color = muted)
        beside?.let { Words(it, color = muted, maxLines = 1) }
    }
    Answering(answers, dial.name, modifier = Modifier.weight(1f).fillMaxWidth()) {
        Gauge(shareOf(value, dial.range), value?.let(dial.text).orNone(), stringResource(dial.name), it)
    }
    Row(horizontalArrangement = spacedBy(8.dp)) {
        val button = Modifier.weight(1f).height(56.dp)
        Step(dial, -1, answers, button)
        Step(dial, 1, answers, button)
    }
}

/** A [dial] without its gauge, in a narrow column: more, the value, less. */
@Composable
private fun Level(dial: Dial, answers: Answers, modifier: Modifier) =
    Column(modifier, spacedBy(8.dp), Alignment.CenterHorizontally) {
        FittedWords(stringResource(dial.label), Modifier.semantics { heading() }, color = DeckTheme.colors.muted)
        val button = Modifier.fillMaxWidth().height(56.dp)
        val name = stringResource(dial.name)
        Step(dial, 1, answers, button)
        Answering(answers, dial.name, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Box(it.semantics(mergeDescendants = true) { contentDescription = name }, Alignment.Center) {
                Numeral(dial.value?.let(dial.text).orNone(), 40)
            }
        }
        Step(dial, -1, answers, button)
    }

/** One less or one more. LO and HI are a step outside the range. */
@Composable
private fun Step(dial: Dial, by: Int, answers: Answers, modifier: Modifier) {
    val label = stringResource(if (by < 0) R.string.less else R.string.more, stringResource(dial.name))
    val works = dial.value != null && if (by < 0) dial.value > dial.range.first else dial.value < dial.range.last
    IconButton(if (by < 0) DeckIcon.MINUS else DeckIcon.PLUS, label, modifier, enabled = works) {
        answers.tell(dial.name) { dial.step(by) }
    }
}
