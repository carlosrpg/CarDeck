package com.carlosrpg.cardeck.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.model.Skin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A value on its scale, in the skin's form, with [number] on it. [value] and [second] are 0..1; [value] null or NaN: the car does not
 * say, and the scale stays empty. [second] is a second scale (the tank beside the battery): Blocks has no place for it, so its
 * number must also be written beside the gauge. Takes the size it is given; [label] is what a screen reader says.
 */
@Composable
fun Gauge(value: Float?, number: String, label: String, modifier: Modifier = Modifier, second: Float? = null, unit: String? = null) {
    val colors = DeckTheme.colors
    val style = DeckTheme.style
    BoxWithConstraints(modifier.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val line = Stroke(style.gauge, cap = if (style.skin == Skin.TRAIL) StrokeCap.Butt else StrokeCap.Round)
                val thin = Stroke(style.gauge * .7f, cap = StrokeCap.Round)
                val scale = size.minDimension / 200
                onDrawBehind {
                    withTransform({
                        translate((size.width - 200 * scale) / 2, (size.height - 200 * scale) / 2)
                        scale(scale, scale, Offset.Zero)
                    }) { scale(style.skin, colors, value.share(), second.share(), line, thin) }
                }
            },
        )
        // Where the number is, as a share of the drawing's height, and how large. As in the prototype, except for Chrono: the space
        // over its bar would be a hole in a card.
        val (centre, size) = when (style.skin) {
            Skin.CHRONO -> .39f to .34f
            Skin.HORIZON -> .66f to .25f
            Skin.MATRIX -> .33f to .32f
            Skin.BLOCKS -> .5f to .23f
            else -> .5f to .26f
        }
        // Alone on its scale it can be larger. Four digits have to fit where three do.
        val alone = if (unit == null && style.skin != Skin.CHRONO && style.skin != Skin.MATRIX) 1.25f else 1f
        val font = (side.value * size * alone * minOf(1f, 3.4f / number.length)).roundToInt()
        Box(Modifier.size(side), BiasAlignment(0f, centre * 2 - 1)) {
            if (style.skin == Skin.MATRIX) {
                Numeral(number, font, unit = unit, unitSize = TextSize.SMALL)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Numeral(number, font)
                    if (unit != null && style.skin != Skin.BLOCKS) {
                        Words(unit, size = TextSize.SMALL, color = colors.muted, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Into 0..1; NaN, a feed's 0/0, is no value. */
internal fun Float?.share() = this?.takeUnless { it.isNaN() }?.coerceIn(0f, 1f)

/** On 200 x 200. Angles are clockwise from the top. */
private fun DrawScope.scale(skin: Skin, colors: DeckColors, value: Float?, second: Float?, line: Stroke, thin: Stroke) {
    val p = value ?: 0f
    when (skin) {
        Skin.AURORA -> {
            arc(90f, -135f, 270f, colors.track, line)
            if (p > 0) arc(90f, -135f, 270 * p, colors.accent, line)
            if (second != null) {
                arc(75f, -135f, 270f, colors.track, thin)
                if (second > 0) arc(75f, -135f, 270 * second, colors.accent2, thin)
            }
        }
        Skin.CHRONO -> {
            bar(160f, 18f, 1f, colors.track)
            bar(160f, 18f, p, colors.accent)
            if (second != null) {
                bar(183f, 8f, 1f, colors.track)
                bar(183f, 8f, second, colors.accent2)
            }
        }
        Skin.HORIZON -> {
            arc(92f, -90f, 180f, colors.track, line, 128f)
            if (second != null) {
                arc(75f, -90f, 180f, colors.track, thin, 128f)
                if (second > 0) arc(75f, -90f, 180 * second, colors.accent2, thin, 128f)
            }
            if (value != null) {
                if (p > 0) arc(92f, -90f, 180 * p, colors.accent, line, 128f)
                val sun = at(92f, -90 + 180 * p, 128f)
                drawCircle(colors.accent, 22f, sun, alpha = .22f)
                drawCircle(colors.accent, 13f, sun)
            }
        }
        Skin.TRAIL -> {
            repeat(30) { i -> arc(88f, -134f + i * 9, 6.5f, if ((i + .5f) / 30 <= p) colors.accent else colors.track, line) }
            if (second != null) {
                arc(72f, -135f, 270f, colors.track, thin)
                if (second > 0) arc(72f, -135f, 270 * second, colors.accent2, thin)
            }
            if (value != null) {
                val angle = -135 + 270 * p
                val points = listOf(at(78f, angle), at(64f, angle - 7), at(64f, angle + 7))
                drawPath(Path().apply {
                    moveTo(points[0].x, points[0].y)
                    lineTo(points[1].x, points[1].y)
                    lineTo(points[2].x, points[2].y)
                    close()
                }, colors.text)
            }
        }
        Skin.MATRIX -> {
            // A hundred lights, one for each percent.
            val lit = (p * 100).roundToInt()
            repeat(100) { i -> light(i / 5, 190 - i % 5 * 9.7f, if (i < lit) colors.accent else colors.track) }
            if (second != null) light((second * 20).toInt().coerceAtMost(19), 137f, colors.accent2)
        }
        Skin.BLOCKS -> repeat(12) { i ->
            drawCircle(if ((i + .5f) / 12 <= p) colors.accent else colors.track, 17f, at(82f, i * 30f + 15))
        }
    }
}

private fun at(radius: Float, angle: Float, cy: Float = 100f): Offset {
    val a = (angle - 90) * PI / 180
    return Offset(100 + radius * cos(a).toFloat(), cy + radius * sin(a).toFloat())
}

private fun DrawScope.arc(radius: Float, start: Float, sweep: Float, color: Color, stroke: Stroke, cy: Float = 100f) =
    drawArc(color, start - 90, sweep, false, Offset(100 - radius, cy - radius), Size(2 * radius, 2 * radius), style = stroke)

private fun DrawScope.bar(top: Float, height: Float, share: Float, color: Color) =
    drawRect(color, Offset(12f, top), Size(176 * share, height))

private fun DrawScope.light(column: Int, y: Float, color: Color) = drawCircle(color, 3.6f, Offset(7.8f + column * 9.7f, y))
