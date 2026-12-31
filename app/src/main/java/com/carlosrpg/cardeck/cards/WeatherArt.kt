package com.carlosrpg.cardeck.cards

import android.graphics.Paint
import android.graphics.Region
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.weather.Sky
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A picture of the sky in the skin's own hand: Aurora glows, Chrono engraves lines, Horizon has a striped sun, Trail cuts corners,
 * Matrix lights dots and Blocks stacks round shapes. [label] is null when a text beside it says the same.
 */
@Composable
fun SkyArt(sky: Sky, day: Boolean, size: Dp, modifier: Modifier = Modifier, label: String? = null) {
    val skin = DeckTheme.style.skin
    val ink = inkOf(skin, DeckTheme.colors.text.luminanceIsHigh())
    val back = DeckTheme.colors.solid
    Spacer(
        modifier.size(size).semantics { label?.let { contentDescription = it } }.drawWithCache {
            val parts = parts(skin, sky, day, ink)
            val dots = if (skin == Skin.MATRIX) dotsOf(parts, if (size < 48.dp) 13 else 19) else emptyList()
            onDrawBehind {
                scale(this.size.minDimension / 100, Offset.Zero) { if (dots.isEmpty()) draw(skin, parts, back) else draw(dots) }
            }
        },
    )
}

/** Light text means a dark card. */
private fun Color.luminanceIsHigh() = red + green + blue > 1.5f

private class Ink(val sun: Color, val cloud: Color, val far: Color, val water: Color)

private fun ink(sun: Long, cloud: Long, far: Long, water: Long) = Ink(Color(sun), Color(cloud), Color(far), Color(water))

private fun inkOf(skin: Skin, dark: Boolean): Ink = when (skin) {
    Skin.AURORA -> if (dark) ink(0xFFFFD166, 0xFFE4F3F0, 0xFF7E9AA6, 0xFF62D8FF) else ink(0xFFEFA00B, 0xFF7FA9B3, 0xFFB4CFD4, 0xFF0C7FA8)
    Skin.CHRONO -> if (dark) ink(0xFFFF6A2B, 0xFFF0E8D4, 0xFFAAA390, 0xFFE9C46A) else ink(0xFFC23A0A, 0xFF14181C, 0xFF7B8288, 0xFF1D4F8C)
    Skin.HORIZON -> if (dark) ink(0xFFFFB067, 0xFFF4E6F0, 0xFF9C8BB8, 0xFF8FC7FF) else ink(0xFFE9803B, 0xFF7E9CB0, 0xFFB5CBD8, 0xFF1F7FA6)
    Skin.TRAIL -> if (dark) ink(0xFFE8B321, 0xFFDDE2C2, 0xFF7F8A66, 0xFF7FC4C0) else ink(0xFFCF7A12, 0xFF77805A, 0xFFB3B48F, 0xFF2E7280)
    Skin.MATRIX -> if (dark) ink(0xFFFF3B30, 0xFFFFFFFF, 0xFF707070, 0xFFFFFFFF) else ink(0xFFD3180D, 0xFF0B0B0B, 0xFFA8A8A5, 0xFF0B0B0B)
    Skin.BLOCKS -> if (dark) ink(0xFFFFD23F, 0xFFFFF6E0, 0xFFB79A5A, 0xFF7CC4FF) else ink(0xFFFF7A2F, 0xFFFFFFFF, 0xFFD8B24A, 0xFF2F62D9)
}

/** On 100 x 100, the first behind the others. */
private class Part(val path: Path, val color: Color, val cloud: Boolean = false)

private fun parts(skin: Skin, sky: Sky, day: Boolean, ink: Ink): List<Part> {
    fun light(x: Float, y: Float, r: Float) = if (day) sun(skin, x, y, r, ink.sun) else listOf(Part(moon(x, y, r * 1.35f), ink.sun))
    fun cloud(x: Float, y: Float, w: Float, color: Color = ink.cloud) = Part(cloud(skin, x, y, w), color, cloud = true)
    fun drop(x: Float, y: Float, length: Float) = when (skin) {
        Skin.BLOCKS -> Part(line(x, y, x - length * .2f, y + length * .45f, 8.5f), ink.water)
        Skin.TRAIL -> Part(line(x, y, x - length * .5f, y + length, 5.5f, Paint.Cap.BUTT), ink.water)
        else -> Part(line(x, y, x - length * .3f, y + length, if (skin == Skin.CHRONO) 1f else 5f), ink.water)
    }
    return when (sky) {
        Sky.CLEAR -> light(50f, 50f, 21f) + if (day) emptyList() else {
            listOf(disc(81f, 24f, 3.4f), disc(88f, 47f, 2.2f), disc(74f, 78f, 2.6f)).map { Part(it, ink.cloud) }
        }
        Sky.PARTLY_CLOUDY -> light(36f, 35f, 16f) + cloud(57f, 62f, 74f)
        Sky.CLOUDY -> listOf(cloud(67f, 39f, 54f, ink.far), cloud(44f, 59f, 78f))
        Sky.FOG -> listOf(cloud(50f, 38f, 74f)) + listOf(Triple(14f, 72f, 72f), Triple(27f, 87f, 85f)).map { (from, to, y) ->
            val cap = if (skin == Skin.TRAIL) Paint.Cap.BUTT else Paint.Cap.ROUND
            Part(line(from, y, to, y, if (skin == Skin.CHRONO) 1f else 5.5f, cap), ink.far)
        }
        Sky.DRIZZLE -> listOf(cloud(50f, 40f, 78f)) + listOf(34f to 72f, 52f to 80f, 69f to 72f).map { (x, y) -> drop(x, y, 9f) }
        Sky.RAIN -> listOf(cloud(50f, 38f, 80f)) + listOf(30f to 70f, 46f to 74f, 61f to 70f, 77f to 74f).map { (x, y) -> drop(x, y, 20f) }
        Sky.SNOW -> listOf(cloud(50f, 39f, 78f)) +
            listOf(31f to 76f, 50f to 87f, 69f to 76f).map { (x, y) -> Part(flake(skin, x, y), ink.water) }
        Sky.THUNDER -> listOf(cloud(50f, 38f, 82f, ink.far.takeIf { skin != Skin.CHRONO } ?: ink.cloud), Part(bolt(), ink.sun))
    }
}

private fun sun(skin: Skin, x: Float, y: Float, r: Float, color: Color): List<Part> {
    fun around(count: Int, ray: (dx: Float, dy: Float) -> Path) =
        List(count) { val a = it * 2 * PI / count; Part(ray(cos(a).toFloat(), sin(a).toFloat()), color) }
    fun rays(count: Int, from: Float, to: Float, width: Float) =
        around(count) { dx, dy -> line(x + dx * r * from, y + dy * r * from, x + dx * r * to, y + dy * r * to, width) }
    return when (skin) {
        Skin.AURORA -> listOf(Part(disc(x, y, r), color)) + rays(8, 1.5f, 1.95f, r * .2f)
        Skin.CHRONO -> listOf(Part(disc(x, y, r), color), Part(disc(x, y, r * .55f), color)) + rays(16, 1.35f, 1.9f, 1f)
        Skin.HORIZON -> {
            var whole = disc(x, y, r * 1.55f)
            // The bands of a sun in the haze, wider towards the ground.
            listOf(.35f to .1f, .72f to .15f, 1.12f to .2f).forEach { (at, high) ->
                val band = Path().apply { addRect(Rect(x - 2 * r, y + at * r, x + 2 * r, y + (at + high) * r)) }
                whole = Path.combine(PathOperation.Difference, whole, band)
            }
            listOf(Part(whole, color))
        }
        Skin.TRAIL -> listOf(Part(disc(x, y, r), color)) + around(8) { dx, dy ->
            polygon(
                x + dx * r * 2f to y + dy * r * 2f, x + dx * r * 1.3f - dy * r * .3f to y + dy * r * 1.3f + dx * r * .3f,
                x + dx * r * 1.3f + dy * r * .3f to y + dy * r * 1.3f - dx * r * .3f,
            )
        }
        Skin.MATRIX -> listOf(Part(disc(x, y, r), color)) + rays(8, 1.55f, 2.05f, r * .22f)
        Skin.BLOCKS -> listOf(Part(disc(x, y, r * 1.05f), color)) +
            around(8) { dx, dy -> disc(x + dx * r * 1.7f, y + dy * r * 1.7f, r * .27f) }
    }
}

/** [w] wide, its middle at [x], [y]. */
private fun cloud(skin: Skin, x: Float, y: Float, w: Float): Path {
    fun at(dx: Float, dy: Float) = x + dx * w to y + dy * w
    if (skin == Skin.TRAIL) return polygon(
        at(-.5f, .27f), at(-.5f, .08f), at(-.38f, -.04f), at(-.27f, -.04f), at(-.27f, -.18f), at(-.12f, -.33f), at(.1f, -.33f),
        at(.25f, -.18f), at(.25f, -.08f), at(.37f, -.08f), at(.5f, .05f), at(.5f, .27f),
    )
    val base = Path().apply { addRoundRect(RoundRect(x - .5f * w, y, x + .5f * w, y + .27f * w, CornerRadius(.135f * w))) }
    val puffs = if (skin == Skin.BLOCKS) listOf(Triple(-.17f, -.02f, .23f), Triple(.2f, .03f, .19f)) else {
        listOf(Triple(-.28f, .06f, .2f), Triple(-.02f, -.06f, .28f), Triple(.27f, .05f, .21f))
    }
    return puffs.fold(base) { all, (dx, dy, r) -> Path.combine(PathOperation.Union, all, disc(x + dx * w, y + dy * w, r * w)) }
}

private fun moon(x: Float, y: Float, r: Float) =
    Path.combine(PathOperation.Difference, disc(x, y, r), disc(x + r * .48f, y - r * .34f, r * .84f))

private fun bolt() = polygon(56f to 54f, 36f to 80f, 49f to 80f, 42f to 99f, 66f to 71f, 53f to 71f, 62f to 54f)

private fun flake(skin: Skin, x: Float, y: Float): Path {
    if (skin == Skin.BLOCKS || skin == Skin.MATRIX) return disc(x, y, 5.5f)
    return Path().apply {
        repeat(3) {
            val a = it * PI / 3 + PI / 2
            val (dx, dy) = (cos(a) * 6.5).toFloat() to (sin(a) * 6.5).toFloat()
            addPath(line(x - dx, y - dy, x + dx, y + dy, if (skin == Skin.CHRONO) 1f else 2.8f))
        }
    }
}

private fun disc(x: Float, y: Float, r: Float) = Path().apply { addOval(Rect(Offset(x, y), r)) }

private fun polygon(vararg points: Pair<Float, Float>) = Path().apply {
    points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
    close()
}

/** As a surface, so that every part is drawn the same way. */
private fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, cap: Paint.Cap = Paint.Cap.ROUND): Path {
    val middle = android.graphics.Path().apply {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }
    val paint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = cap
    }
    return android.graphics.Path().also { paint.getFillPath(middle, it) }.asComposePath()
}

private fun DrawScope.draw(skin: Skin, parts: List<Part>, back: Color) = parts.forEach { part ->
    when (skin) {
        Skin.CHRONO -> {
            // What is behind an engraved cloud does not show through it.
            if (part.cloud) drawPath(part.path, back)
            drawPath(part.path, part.color, style = Stroke(2.4f, join = StrokeJoin.Round))
        }
        Skin.AURORA -> {
            val at = part.path.getBounds()
            if (part.cloud) {
                drawPath(part.path, back)
                drawPath(part.path, Brush.verticalGradient(listOf(part.color, part.color.copy(alpha = .55f)), at.top, at.bottom))
            } else {
                if (minOf(at.width, at.height) > 24) {
                    val glow = Brush.radialGradient(listOf(part.color.copy(alpha = .38f), Color.Transparent), at.center, at.width * 1.15f)
                    drawCircle(glow, at.width * 1.15f, at.center)
                }
                drawPath(part.path, part.color)
            }
        }
        else -> {
            // A thin edge keeps what is in front apart from what is behind.
            if (part.cloud) drawPath(part.path, back, style = Stroke(5f, join = StrokeJoin.Round))
            drawPath(part.path, part.color, style = Fill)
        }
    }
}

private class Dot(val at: Offset, val radius: Float, val color: Color)

/** The lights of a board of [count] x [count] that the parts cover; the one in front wins. */
private fun dotsOf(parts: List<Part>, count: Int): List<Dot> {
    val step = 100f / count
    val fine = 10
    val board = Region(0, 0, 100 * fine, 100 * fine)
    val regions = parts.map { part ->
        val large = android.graphics.Path(part.path.asAndroidPath())
        large.transform(android.graphics.Matrix().apply { setScale(10f, 10f) })
        Region().apply { setPath(large, board) } to part.color
    }
    return (0 until count * count).mapNotNull { i ->
        val at = Offset((i % count + .5f) * step, (i / count + .5f) * step)
        regions.lastOrNull { (region) -> region.contains((at.x * fine).toInt(), (at.y * fine).toInt()) }
            ?.let { Dot(at, step * .42f, it.second) }
    }
}

private fun DrawScope.draw(dots: List<Dot>) = dots.forEach { drawCircle(it.color, it.radius, it.at) }
