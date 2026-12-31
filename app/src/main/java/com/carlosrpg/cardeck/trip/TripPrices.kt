package com.carlosrpg.cardeck.trip

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextLine
import com.carlosrpg.cardeck.theme.Words
import java.text.NumberFormat

/** What the driver pays for a litre and for a kWh. Null: not said. */
data class TripPrices(val litre: Double? = null, val kwh: Double? = null) {
    /** Null when something that was used has no price, or it is not known how much was used. */
    fun cost(litres: Double?, kwh: Double?): Double? {
        if (litres == null || kwh == null || this == TripPrices()) return null
        // A battery that ended fuller than it began was filled by the fuel, which is paid already.
        val fuel = if (litres > 0) litres * (litre ?: return null) else 0.0
        val energy = if (kwh > 0) kwh * (this.kwh ?: return null) else 0.0
        return fuel + energy
    }
}

/** As typed, with a comma or a point; null when it is no price. */
internal fun priceOf(text: String) = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..1_000.0 }

internal fun isWrong(text: String) = text.isNotBlank() && priceOf(text) == null

/** For the settings. An empty line is "not said"; one that is no price changes nothing, and says so. */
@Composable
internal fun TripPriceLines(prices: TripPrices, onChange: (TripPrices) -> Unit) = Row(horizontalArrangement = spacedBy(Space.gap)) {
    PriceLine(prices.litre, stringResource(R.string.trips_price_litre), 6.19, Modifier.weight(1f)) { onChange(prices.copy(litre = it)) }
    PriceLine(prices.kwh, stringResource(R.string.trips_price_kwh), .95, Modifier.weight(1f)) { onChange(prices.copy(kwh = it)) }
}

private fun typed(price: Double) = NumberFormat.getInstance().apply { isGroupingUsed = false }.format(price)

@Composable
private fun PriceLine(price: Double?, label: String, example: Double, modifier: Modifier, onChange: (Double?) -> Unit) {
    // What is typed stays as it is: "6," is on its way to "6,49".
    var text by remember { mutableStateOf(price?.let(::typed).orEmpty()) }
    Column(modifier, spacedBy(4.dp)) {
        // The line has it too, for a screen reader.
        Words(label, Modifier.clearAndSetSemantics { }, color = DeckTheme.colors.muted)
        TextLine(
            text, label, Modifier.fillMaxWidth(), hint = stringResource(R.string.trips_price_example, typed(example)),
            keyboard = KeyboardType.Decimal,
        ) {
            text = it
            if (!isWrong(it)) onChange(priceOf(it))
        }
        if (isWrong(text)) Words(
            stringResource(R.string.trips_price_wrong), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = DeckTheme.colors.warning,
        )
    }
}
