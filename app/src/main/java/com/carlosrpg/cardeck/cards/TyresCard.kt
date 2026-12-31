package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckColors
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.TextSize

private val WHEELS = listOf(R.string.tyre_front_left, R.string.tyre_front_right, R.string.tyre_rear_left, R.string.tyre_rear_right)

/** The car from above, its front up, and the pressure beside each wheel. With no pressure at all, why. */
@Composable
internal fun TyresCard(actions: CardActions) = DeckCard(
    Modifier.fillMaxSize(), BuiltinCard.TYRES, stringResource(R.string.card_tyres), trailing = "psi",
) {
    val car = actions.car.shown(CarGroup.TYRES)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val picture = minOf(maxHeight * (CAR.width / CAR.height), maxWidth * .4f)
        val size = minOf((maxWidth - picture).value / 2 * .55f, maxHeight.value * .3f, 80f).toInt()
        val low = car.tyreAlerts ?: List(4) { null }
        Row(Modifier.fillMaxSize(), spacedBy(4.dp)) {
            val side = Modifier.weight(1f).fillMaxHeight()
            Side(listOf(0, 2), car.tyreKpa, low, size, side)
            val colors = DeckTheme.colors
            Spacer(Modifier.width(picture).fillMaxHeight().drawBehind { car(colors, low) })
            Side(listOf(1, 3), car.tyreKpa, low, size, side)
        }
    }
    if (car.tyreKpa.orEmpty().all { it == null }) FittedWords(
        stringResource(R.string.tyres_none), Modifier.fillMaxWidth(), TextSize.SMALL, maxLines = 4, color = DeckTheme.colors.muted,
        align = TextAlign.Center,
    )
}

@Composable
private fun Side(wheels: List<Int>, pressures: List<Double?>?, low: List<Boolean?>, size: Int, modifier: Modifier) = Column(modifier) {
    wheels.forEach { i ->
        val text = psi(pressures?.get(i)).orNone()
        val alert = low[i] == true
        val description = listOfNotNull(
            stringResource(WHEELS[i], text), stringResource(R.string.car_tyre_warning).takeIf { low[i] != false },
            stringResource(R.string.unavailable).takeIf { low[i] == null },
        ).joinToString(". ")
        Column(
            Modifier.weight(1f).align(Alignment.CenterHorizontally).clearAndSetSemantics { contentDescription = description },
            spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Numeral(text, size, color = if (alert) DeckTheme.colors.warning else DeckTheme.colors.text)
            if (alert) Glyph(DeckIcon.WARNING, size = 26, color = DeckTheme.colors.warning)
        }
    }
}

private val CAR = Size(100f, 190f)
private const val BODY =
    "M50 4C66 4 78 8 82 22C85 34 84 48 85 60L86 140C87 158 85 172 80 180C74 187 62 187 50 187S26 187 20 180C15 172 13 158 14 140" +
        "L15 60C16 48 15 34 18 22C22 8 34 4 50 4Z"
private const val GLASS =
    "M24 66C38 56 62 56 76 66L71 86C58 81 42 81 29 86ZM29 150C42 155 58 155 71 150L75 166C60 173 40 173 25 166Z"
private const val MIRRORS = "M15 68L5 75M85 68L95 75"

/** A wheel is only an outline while the car does not say whether it has a warning. */
private fun DrawScope.car(colors: DeckColors, low: List<Boolean?>) {
    val scale = minOf(size.width / CAR.width, size.height / CAR.height)
    withTransform({
        translate((size.width - CAR.width * scale) / 2, (size.height - CAR.height * scale) / 2)
        scale(scale, scale, Offset.Zero)
    }) {
        listOf(Offset(3f, 28f), Offset(83f, 28f), Offset(3f, 126f), Offset(83f, 126f)).forEachIndexed { i, at ->
            val style = if (low[i] == null) Stroke(2f) else Fill
            drawRoundRect(if (low[i] == true) colors.warning else colors.muted, at, Size(14f, 34f), CornerRadius(5f), style)
        }
        fun path(data: String) = PathParser().parsePathString(data).toPath()
        val body = path(BODY)
        drawPath(body, colors.solid)
        drawPath(body, colors.track)
        drawPath(body, colors.muted, style = Stroke(2f))
        drawPath(path(MIRRORS), colors.muted, style = Stroke(5f))
        drawPath(path(GLASS), colors.muted, alpha = .55f)
    }
}
