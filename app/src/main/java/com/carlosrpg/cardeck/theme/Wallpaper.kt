package com.carlosrpg.cardeck.theme

import android.graphics.Bitmap
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import com.carlosrpg.cardeck.model.Skin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The skin's wallpaper. A window that is not the whole screen passes the [screen] and [at], its place on it, and gets its part, so that
 * all of them join. Until the picture is there, a fraction of a second after a change, the last one of the same size stays.
 */
@Composable
fun Wallpaper(modifier: Modifier = Modifier, screen: IntSize? = null, at: IntOffset = IntOffset.Zero) =
    BoxWithConstraints(modifier.fillMaxSize()) {
        val look = Look(
            DeckTheme.style.skin, DeckTheme.palette.base, screen ?: IntSize(constraints.maxWidth, constraints.maxHeight),
            LocalDensity.current.density,
        )
        val picture by produceState<Picture?>(null, look) { value = Picture.of(look) }
        // The picture is of the whole screen, and a pane's window can be larger than the pane.
        Spacer(Modifier.fillMaxSize().clipToBounds().drawBehind {
            val last = picture?.takeIf { it.look.size == look.size } ?: Picture.last(look.size)
                ?: return@drawBehind drawRect(look.colors.background)
            drawImage(last.image, Offset(-at.x.toFloat(), -at.y.toFloat()))
        })
    }

private data class Look(val skin: Skin, val colors: DeckColors, val size: IntSize, val density: Float)

/**
 * The whole screen's wallpaper, drawn once and off the main thread. Every window shows its part of this one, about 11 MB. The last two
 * sizes are kept: the screen held so and turned.
 */
private class Picture(val look: Look, val image: ImageBitmap) {
    companion object {
        private val one = Mutex()

        @Volatile private var kept = emptyList<Picture>()

        fun last(size: IntSize) = kept.find { it.look.size == size }

        suspend fun of(look: Look): Picture = one.withLock {
            last(look.size)?.takeIf { it.look == look } ?: withContext(Dispatchers.Default) {
                val image = ImageBitmap(look.size.width.coerceAtLeast(1), look.size.height.coerceAtLeast(1), hasAlpha = false)
                CanvasDrawScope().draw(Density(look.density), LayoutDirection.Ltr, Canvas(image), look.size.toSize()) {
                    wallpaper(look.skin, look.colors)
                }
                // In the graphics memory: otherwise each window would send all of it there again.
                Picture(look, image.asAndroidBitmap().copy(Bitmap.Config.HARDWARE, false)?.asImageBitmap() ?: image)
            }.also { new -> kept = (kept.filter { it.look.size != look.size } + new).takeLast(2) }
        }
    }
}

/** What the wallpaper can put behind a translucent card, for the contrast test. */
internal fun wallpaperColors(skin: Skin, colors: DeckColors): List<Color> = listOf(colors.background) + when (skin) {
    Skin.AURORA -> bands(colors).map { it.second }.let { (teal, green, violet) ->
        // The green one also crosses the teal one.
        listOf(teal, green, violet).map { it.compositeOver(colors.background) } + green.compositeOver(teal.compositeOver(colors.background))
    }
    Skin.HORIZON -> horizon(colors).run { sky.map { it.second } + ridges + Sun }
    else -> listOf(colors.track.compositeOver(colors.background))
}

/** The whole wallpaper on the whole screen; one dp is one unit of the prototype. */
private fun DrawScope.wallpaper(skin: Skin, colors: DeckColors) {
    drawRect(colors.background)
    when (skin) {
        Skin.HORIZON -> drawRect(Brush.verticalGradient(*horizon(colors).sky.toTypedArray()))
        Skin.MATRIX -> return dots(colors)
        else -> Unit
    }
    // The prototype's drawing covers the screen, whatever its form.
    val scale = maxOf(size.width / ART.width, size.height / ART.height)
    withTransform({
        translate((size.width - ART.width * scale) / 2, (size.height - ART.height * scale) / 2)
        scale(scale, scale, Offset.Zero)
    }) {
        when (skin) {
            Skin.AURORA -> aurora(colors)
            Skin.CHRONO -> guilloche(colors)
            Skin.HORIZON -> mountains(colors)
            Skin.TRAIL -> contours(colors)
            Skin.BLOCKS -> flowers(colors)
            Skin.MATRIX -> Unit
        }
    }
}

private val ART = Size(800f, 1174f)
internal val DeckColors.isDark get() = text.red > .5f

private const val TEAL = "M-60 420C120 300 260 520 430 380S720 220 880 330V560C720 430 600 600 430 580S140 520-60 640Z"
private const val GREEN = "M-60 90C110 10 230 230 400 120S690 10 880 130V330C740 210 610 330 420 330S150 210-60 340Z"
private const val VIOLET = "M-60 820C160 690 300 930 480 800S740 720 880 790V1010C700 930 560 1050 420 990S120 930-60 1040Z"

private fun bands(colors: DeckColors): List<Pair<String, Color>> = listOf(
    TEAL to Color(0xFF12A3B8).copy(alpha = if (colors.isDark) .45f else .32f),
    GREEN to Color(0xFF1FD79A).copy(alpha = if (colors.isDark) .5f else .32f),
    VIOLET to Color(0xFF6E48E8).copy(alpha = if (colors.isDark) .55f else .32f),
)

/** Android 11 has no blur to ask for: the bands are drawn at an eighth of the size, softened there once, and stretched. */
private fun DrawScope.aurora(colors: DeckColors) {
    val small = ImageBitmap((ART.width / SOFT).toInt(), (ART.height / SOFT).toInt())
    CanvasDrawScope().draw(this, layoutDirection, Canvas(small), Size(small.width.toFloat(), small.height.toFloat())) {
        drawRect(colors.background)
        scale(1f / SOFT, Offset.Zero) {
            bands(colors).forEach { (path, color) -> drawPath(PathParser().parsePathString(path).toPath(), color) }
        }
    }
    val bitmap = small.asAndroidBitmap()
    val pixels = IntArray(small.width * small.height)
    bitmap.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    bitmap.setPixels(soften(pixels, small.width, small.height), 0, small.width, 0, 0, small.width, small.height)
    drawImage(small, dstSize = IntSize(ART.width.toInt(), ART.height.toInt()))
    // Smaller and fainter than the prototype's: without its blur they would show through the cards, as dots among the letters.
    if (colors.isDark) for (i in 0 until 70) {
        drawCircle(Star, .8f, Offset(i * 197 % 800f, i * 331 % 1174f), alpha = .25f)
    }
}

private const val SOFT = 8
private val Star = Color(0xFFDDFFFF)

/** Three passes of a running mean 7 wide, each way: close to a Gaussian of the prototype's 26 units. Opaque pixels. */
internal fun soften(source: IntArray, width: Int, height: Int): IntArray {
    var from = source
    repeat(3) {
        for ((dx, dy) in listOf(1 to 0, 0 to 1)) {
            val to = IntArray(from.size)
            for (y in 0 until height) for (x in 0 until width) {
                var r = 0
                var g = 0
                var b = 0
                for (k in -3..3) {
                    val p = from[(y + k * dy).coerceIn(0, height - 1) * width + (x + k * dx).coerceIn(0, width - 1)]
                    r += p shr 16 and 255
                    g += p shr 8 and 255
                    b += p and 255
                }
                to[y * width + x] = (255 shl 24) or ((r + 3) / 7 shl 16) or ((g + 3) / 7 shl 8) or (b + 3) / 7
            }
            from = to
        }
    }
    return from
}

/** Engine-turned lines: one ellipse, turned sixty times. */
private fun DrawScope.guilloche(colors: DeckColors) {
    val oval = Path().apply { addOval(Rect(-620f, -230f, 620f, 230f)) }
    val all = Path()
    repeat(60) { i ->
        all.addPath(Path().apply {
            addPath(oval)
            transform(Matrix().apply { rotateZ(i * 3f) })
        }, Offset(400f, 587f))
    }
    drawPath(all, colors.text, alpha = .17f, style = Stroke(.8f))
}

private class Horizon(val sky: List<Pair<Float, Color>>, val ridges: List<Color>)

private val Sun = Color(0xFFFFF0CF)
private val DarkGlow = Color(0xFFFFC27A)

private fun horizon(colors: DeckColors) = if (colors.isDark) {
    Horizon(
        listOf(0f to Color(0xFF17183A), .24f to Color(0xFF3D2A5E), .4f to Color(0xFF94476C),
            .53f to Color(0xFFF08B5F), .6f to DarkGlow),
        listOf(Color(0xFFB35F73), Color(0xFF7C4668), Color(0xFF4E3359), Color(0xFF2D2446), Color(0xFF17172F)),
    )
} else {
    Horizon(
        listOf(0f to Color(0xFF8FC3DC), .26f to Color(0xFFBFE0E8), .48f to Color(0xFFF3ECD9), .6f to Color(0xFFFFE2BD)),
        listOf(Color(0xFFB9CFD3), Color(0xFF8FB3BD), Color(0xFF6596A3), Color(0xFF3F7886), Color(0xFF275A68)),
    )
}

/** Base height, relief and phase of each ridge, far to near. */
private val Ridges = listOf(
    Triple(610, 95, 1.1), Triple(690, 90, 2.3), Triple(775, 85, 3.7), Triple(880, 70, 5.2), Triple(990, 55, 7.9),
)

private fun DrawScope.mountains(colors: DeckColors) {
    val sun = Offset(560f, 600f)
    if (colors.isDark) {
        // A glow, and no cream in it: without the prototype's blur a disc shows its edge through the cards, and cream turns grey there.
        val glow = listOf(DarkGlow, DarkGlow.copy(alpha = 0f))
        drawCircle(Brush.radialGradient(glow, sun, 150f), 150f, sun)
    } else {
        drawCircle(Sun, 66f, sun)
    }
    Ridges.zip(horizon(colors).ridges).forEach { (ridge, color) ->
        val (base, relief, phase) = ridge
        val path = Path().apply { moveTo(0f, ART.height) }
        for (x in 0..800 step 10) {
            val u = x / 800.0 * 6.28
            val rise = .55 * sin(u * .9 + phase) + .3 * abs(sin(u * 2.3 + phase * 2)) + .14 * abs(sin(u * 6.1 + phase))
            path.lineTo(x.toFloat(), (base - relief * rise - 20).toFloat())
        }
        path.lineTo(ART.width, ART.height)
        drawPath(path, color)
    }
}

/** The contour lines of four hills, by marching squares. */
private fun DrawScope.contours(colors: DeckColors) {
    val step = 22
    val across = 800 / step + 2
    val down = 1174 / step + 2
    val height = Array(down) { j -> DoubleArray(across) { i -> hill((i * step).toDouble(), (j * step).toDouble()) } }
    val x = IntArray(4)
    val y = IntArray(4)
    for (line in 1..14) {
        val level = line * .08
        val path = Path()
        for (j in 0 until down - 1) for (i in 0 until across - 1) {
            for (k in 0..3) {
                x[k] = i + if (k == 1 || k == 2) 1 else 0
                y[k] = j + if (k > 1) 1 else 0
            }
            var start = true
            for (k in 0..3) {
                val n = (k + 1) % 4
                val a = height[y[k]][x[k]]
                val b = height[y[n]][x[n]]
                if (a > level == b > level) continue
                val t = (level - a) / (b - a)
                val px = ((x[k] + t * (x[n] - x[k])) * step).toFloat()
                val py = ((y[k] + t * (y[n] - y[k])) * step).toFloat()
                if (start) path.moveTo(px, py) else path.lineTo(px, py)
                start = !start
            }
        }
        val major = line % 5 == 0
        drawPath(path, colors.accent2, alpha = if (major) .6f else .42f, style = Stroke(if (major) 2.6f else 1.3f))
    }
}

private fun hill(x: Double, y: Double): Double {
    fun peak(px: Int, py: Int, r: Int, high: Double) = high * exp(-((x - px) * (x - px) + (y - py) * (y - py)) / (r * r))
    return peak(190, 260, 210, 1.0) + peak(640, 480, 240, .9) + peak(250, 860, 260, 1.1) + peak(700, 1050, 190, .8) +
        .07 * sin(x / 47 + y / 90) + .06 * sin(y / 38 - x / 120)
}

private fun DrawScope.dots(colors: DeckColors) {
    val pitch = 16 * density
    val points = ArrayList<Offset>()
    for (j in 0..(size.height / pitch).toInt()) for (i in 0..(size.width / pitch).toInt()) {
        points += Offset((i + .5f) * pitch, (j + .5f) * pitch)
    }
    drawPoints(points, PointMode.Points, colors.track, 3.6f * density, StrokeCap.Round, alpha = .8f)
}

private fun DrawScope.flowers(colors: DeckColors) {
    for ((x, y, r) in listOf(Triple(120f, 180f, 210f), Triple(720f, 640f, 250f), Triple(160f, 1050f, 200f))) {
        val path = Path()
        repeat(12) { i ->
            val angle = i * PI / 6
            path.addOval(Rect(Offset(x + r * .74f * cos(angle).toFloat(), y + r * .74f * sin(angle).toFloat()), r * .27f))
        }
        path.addOval(Rect(Offset(x, y), r * .76f))
        drawPath(path, colors.track, alpha = .35f)
    }
}
