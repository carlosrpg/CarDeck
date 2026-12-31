package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Gauge
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import java.util.Locale

/** The whole range on the scales of the battery and the tank, and how full each is. */
@Composable
internal fun AutonomyCard(actions: CardActions) =
    DeckCard(Modifier.fillMaxSize(), BuiltinCard.AUTONOMY, stringResource(R.string.card_autonomy)) {
        val car = actions.car.shown(CarGroup.ENERGY)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gauge = @Composable { modifier: Modifier ->
                val total = totalRange(car.electricRangeKm, car.fuelRangeKm, car.batterySoc, car.fuelPercent)
                Gauge(
                    car.batterySoc?.let { it / 100f }, total.orNone(),
                    stringResource(R.string.card_autonomy), modifier, second = car.fuelPercent?.let { it / 100f } ?: Float.NaN, unit = "km",
                )
            }
            val colors = DeckTheme.colors
            val wide = maxWidth >= 220.dp + 96.dp && maxHeight < 360.dp
            // In the narrowest the colour alone says which is which.
            val icons = maxWidth >= 170.dp
            val battery = @Composable { modifier: Modifier ->
                val icon = DeckIcon.CHARGE.takeIf { icons }
                Source(car.batterySoc, car.electricRangeKm, R.string.energy_electric, icon, colors.accentText, wide, modifier)
            }
            val tank = @Composable { modifier: Modifier ->
                val icon = DeckIcon.FUEL.takeIf { icons }
                Source(car.fuelPercent, car.fuelRangeKm, R.string.energy_tank, icon, colors.accent2Text, wide, modifier)
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), spacedBy(14.dp)) {
                    gauge(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(104.dp).fillMaxHeight(), Arrangement.SpaceEvenly) {
                        battery(Modifier)
                        tank(Modifier)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), spacedBy(8.dp)) {
                    gauge(Modifier.weight(1f).fillMaxWidth())
                    Row(horizontalArrangement = spacedBy(8.dp)) {
                        battery(Modifier.weight(1f))
                        tank(Modifier)
                    }
                }
            }
        }
    }

/** [named]: with its name; otherwise its [icon] has to do. */
@Composable
private fun Source(percent: Int?, km: Int?, name: Int, icon: DeckIcon?, color: Color, named: Boolean, modifier: Modifier) {
    val label = stringResource(name)
    val range = km?.let { stringResource(R.string.energy_km, it) }.orEmpty()
    val muted = DeckTheme.colors.muted
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = label }) {
        Numeral(percent?.let { "$it%" }.orNone(), if (named) 36 else if (icon != null) 28 else 24, color = color)
        if (named) FittedWords(label, Modifier, TextSize.SMALL, color = muted)
        Row(horizontalArrangement = spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!named && icon != null && km != null) Glyph(icon, size = 17, color = muted)
            Words(range, size = if (named || icon != null) TextSize.SMALL else 13, color = if (named) DeckTheme.colors.text else muted, maxLines = 1)
        }
    }
}

/** What the car itself shows for its last 50 km. */
@Composable
internal fun ConsumptionCard(actions: CardActions) = DeckCard(
    Modifier.fillMaxSize(), BuiltinCard.CONSUMPTION, stringResource(R.string.card_consumption),
    trailing = stringResource(R.string.consumption_last_50),
) {
    val car = actions.car.shown(CarGroup.LAST_50)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val colors = DeckTheme.colors
        val electric = @Composable { modifier: Modifier ->
            Use(car.last50Kwh, "kWh/100 km", R.string.energy_electric, DeckIcon.CHARGE, colors.accentText, modifier)
        }
        val fuel = @Composable { modifier: Modifier ->
            Use(car.last50Fuel, "L/100 km", R.string.energy_fuel, DeckIcon.FUEL, colors.accent2Text, modifier)
        }
        if (maxWidth >= 420.dp) Row(Modifier.fillMaxSize(), spacedBy(24.dp)) {
            val half = Modifier.weight(1f).fillMaxHeight()
            electric(half)
            fuel(half)
        } else Column(Modifier.fillMaxSize(), spacedBy(4.dp)) {
            val half = Modifier.weight(1f).fillMaxWidth()
            electric(half)
            fuel(half)
        }
    }
}

/** The width of "16,3" for its size, in the widest of the fonts. */
private const val DIGITS = 2.15f

@Composable
private fun Use(value: Double?, unit: String, name: Int, icon: DeckIcon, color: Color, modifier: Modifier) =
    BoxWithConstraints(modifier, Alignment.CenterStart) {
        val small = maxWidth < 240.dp
        val gap = if (small) 8 else 12
        val glyph = if (small) 28 else 34
        // The names take 74 in the smallest letters.
        val size = minOf(maxHeight.value * .8f, maxWidth.value * .23f, (maxWidth.value - glyph - 2 * gap - 74) / DIGITS, 96f).toInt()
        Row(horizontalArrangement = spacedBy(gap.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, size = glyph, color = color)
            // The names of both are in a column.
            val number = Modifier.widthIn(min = (size * DIGITS).dp)
            Numeral(oneDecimal(value, Locale.getDefault()), size, number, DeckTheme.colors.text)
            Column(Modifier.weight(1f)) {
                FittedWords(stringResource(name), Modifier.fillMaxWidth(), bold = true)
                FittedWords(unit, Modifier.fillMaxWidth(), TextSize.SMALL, color = DeckTheme.colors.muted)
            }
        }
    }
