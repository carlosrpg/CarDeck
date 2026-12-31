package com.carlosrpg.cardeck.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.RegenLevel
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.DriveMode
import com.carlosrpg.cardeck.car.HOLD_RANGE
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.label
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckSlider
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.TextSize

/** One of the car's modes with its values side by side. In one that the deck does not offer none is on, but it [works]. */
private class Mode(
    val icon: DeckIcon, @param:StringRes val name: Int, val values: List<Int>, val now: Int?, val icons: List<DeckIcon> = emptyList(),
    val works: Boolean = now != null, val set: suspend (Int) -> Verdict,
)

/** How a line says what it is: not at all where there is no space, by an icon before it, or by its name above it. */
private enum class Naming { NONE, ICON, NAME }

/** The drive mode, which makes the car show its own screen for some seconds, is only where there is space for four. */
@Composable
internal fun CarModeCard(actions: CardActions) =
    DeckCard(Modifier.fillMaxSize(), BuiltinCard.CAR_MODE, stringResource(R.string.card_car_mode)) {
        val repo = actions.car
        val car = repo.shown(CarGroup.MODES)
        val answers = rememberAnswers()
        val drive = Mode(
            DeckIcon.DRIVE_MODE, R.string.car_drive_mode, DriveMode.entries.map { it.label }, car.driveMode?.ordinal,
            works = car.driveModeCode != null,
        ) { repo.setDriveMode(DriveMode.entries[it]) }
        val battery = Mode(
            DeckIcon.BATTERY_MODE, R.string.car_battery_mode, BatteryMode.entries.map { it.label }, car.batteryMode?.ordinal,
            listOf(DeckIcon.BATTERY_INITIAL, DeckIcon.BATTERY_SMART, DeckIcon.BATTERY_FORCED),
        ) { repo.setBatteryMode(BatteryMode.entries[it]) }
        val regen = Mode(
            DeckIcon.REGEN, R.string.car_regen, RegenLevel.entries.map { it.label }, car.regen?.ordinal,
            listOf(DeckIcon.REGEN_LOW, DeckIcon.REGEN_MEDIUM, DeckIcon.REGEN_HIGH),
        ) { repo.setRegen(RegenLevel.entries[it]) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val across = if (maxWidth >= 440.dp) 2 else 1
            val short = maxWidth < 240.dp
            val four = across == 2 || maxHeight >= 250.dp
            val line = maxHeight / if (across == 2) 2 else if (four) 4 else 3
            val naming = if (line >= 82.dp) Naming.NAME else if (maxWidth < 300.dp) Naming.NONE else Naming.ICON
            // Null is the hold target.
            val lines = if (four) listOf(drive, battery, regen, null) else listOf(battery, regen, null)
            // One block of buttons, with letters of one size.
            val alike = lines.filterNotNull().flatMap { it.values }.map { it.text(short) }
            // The first name would pass for a second line of the card's title.
            val under = if (naming == Naming.NAME) 6.dp else 0.dp
            Column(Modifier.fillMaxSize().padding(top = under), spacedBy(8.dp, Alignment.CenterVertically)) {
                lines.chunked(across).forEach { row ->
                    Row(Modifier.weight(1f, fill = false).heightIn(max = 104.dp), spacedBy(18.dp)) {
                        row.forEach { mode ->
                            val place = Modifier.weight(1f).fillMaxHeight()
                            Answering(answers, mode?.name ?: R.string.car_hold_target, modifier = place) {
                                if (mode == null) Hold(actions, car, answers, naming, it)
                                else ModeLine(mode, answers, naming, alike, short, it)
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
private fun Int.text(short: Boolean) = stringResource(if (this == R.string.battery_smart && short) R.string.battery_smart_short else this)

@Composable
private fun ModeLine(mode: Mode, answers: Answers, naming: Naming, alike: List<String>, short: Boolean, modifier: Modifier) {
    val name = stringResource(mode.name)
    Named(name, null, mode.icon, naming, modifier.semantics { contentDescription = name }) { place ->
        val texts = mode.values.map { it.text(short) }
        if (naming == Naming.NONE && mode.icons.isNotEmpty()) {
            Row(place.selectableGroup(), spacedBy(6.dp)) {
                texts.forEachIndexed { i, text ->
                    RailButton(
                        mode.icons[i], text, Modifier.weight(1f).fillMaxHeight(), i == mode.now, enabled = mode.works,
                        onCard = true, alike = alike, size = TextSize.LABEL,
                    ) { answers.tell(mode.name) { mode.set(i) } }
                }
            }
        } else {
            Segments(texts, mode.now ?: -1, place, mode.works, alike) { answers.tell(mode.name) { mode.set(it) } }
        }
    }
}

/** Only in Forced does the car take a target. */
@Composable
private fun Hold(actions: CardActions, car: CarState, answers: Answers, naming: Naming, modifier: Modifier) {
    val raw by actions.car.raw.collectAsStateWithLifecycle()
    val works = canHold(car, raw)
    var held by remember { mutableStateOf<Float?>(null) }
    val percent = held?.let { valueAt(it, HOLD_RANGE) } ?: car.holdTarget
    val name = stringResource(R.string.car_hold_target)
    val number = percent?.let { "$it%" }.orNone()
    Named(name, number.takeIf { naming == Naming.NAME }, DeckIcon.BATTERY_FORCED, naming, modifier) { place ->
        Row(place, spacedBy(10.dp), Alignment.CenterVertically) {
            DeckSlider(shareOf(car.holdTarget, HOLD_RANGE), name, Modifier.weight(1f), works, onMove = { held = it }) {
                answers.tell(R.string.car_hold_target) { actions.car.setHoldTarget(valueAt(it, HOLD_RANGE)) }
            }
            if (naming != Naming.NAME) Box(Modifier.width(52.dp).alpha(if (works || percent == null) 1f else .5f), Alignment.CenterEnd) {
                Numeral(number, 24)
            }
        }
    }
}

@Composable
private fun Named(
    name: String, value: String?, icon: DeckIcon, naming: Naming, modifier: Modifier, content: @Composable (Modifier) -> Unit,
) = when (naming) {
    Naming.NONE -> Box(modifier) { content(Modifier.fillMaxSize()) }
    Naming.ICON -> Row(modifier, spacedBy(12.dp), Alignment.CenterVertically) {
        Glyph(icon, color = DeckTheme.colors.muted)
        // Its own height, or the buttons would be over the middle of the line, where the icon is.
        content(Modifier.weight(1f))
    }
    Naming.NAME -> Column(modifier, spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), spacedBy(8.dp)) {
            FittedWords(name, Modifier.weight(1f), TextSize.SMALL, color = DeckTheme.colors.muted)
            value?.let { Numeral(it, 18) }
        }
        content(Modifier.weight(1f).fillMaxWidth())
    }
}
