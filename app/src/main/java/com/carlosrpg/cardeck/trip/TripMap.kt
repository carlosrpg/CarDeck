package com.carlosrpg.cardeck.trip

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.cards.oneDecimal
import com.carlosrpg.cardeck.theme.DeckColors
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.isDark
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A piece of the map: column and row at a [zoom]. */
internal data class Tile(val zoom: Int, val x: Int, val y: Int)

/** Web Mercator, the world being 1 wide and 1 high. */
internal fun RoutePoint.mercator() =
    (lon + 180) / 360 to (1 - asinh(tan(Math.toRadians(lat.coerceIn(-85.05, 85.05)))) / PI) / 2

private const val MAX_ZOOM = 17

/** The part of the map with all of a route in the middle of [width] x [height] pixels: the closest whole [zoom] with [pad] around it. */
internal class MapView(
    route: List<RoutePoint>, private val width: Double, private val height: Double, pad: Double, private val tile: Double,
) {
    private val at = route.map { it.mercator() }
    private val xs = at.minOf { it.first }..at.maxOf { it.first }
    private val ys = at.minOf { it.second }..at.maxOf { it.second }
    private fun wide(zoom: Int) = tile * (1 shl zoom)
    val zoom = (MAX_ZOOM downTo 1).find {
        (xs.endInclusive - xs.start) * wide(it) <= width - 2 * pad && (ys.endInclusive - ys.start) * wide(it) <= height - 2 * pad
    } ?: 1
    private val left = (xs.start + xs.endInclusive) / 2 * wide(zoom) - width / 2
    private val top = (ys.start + ys.endInclusive) / 2 * wide(zoom) - height / 2

    val points = at.map { (x, y) -> Offset((x * wide(zoom) - left).toFloat(), (y * wide(zoom) - top).toFloat()) }

    /** Each with its upper left corner. */
    val tiles = run {
        val most = 1 shl zoom
        val columns = floor(left / tile).toInt()..floor((left + width) / tile).toInt()
        val rows = maxOf(0, floor(top / tile).toInt())..minOf(most - 1, floor((top + height) / tile).toInt())
        rows.flatMap { y ->
            columns.map { x ->
                Tile(zoom, Math.floorMod(x, most), y) to IntOffset((x * tile - left).roundToInt(), (y * tile - top).roundToInt())
            }
        }
    }
}

/**
 * The standard map of OpenStreetMap, which needs no key. Kept in memory and in the app's cache, as its rules ask, so that a trip seen
 * before shows without the internet. Only for a trip that is open: the server sees which part of the map is asked for.
 */
private object Tiles {
    private val memory = LruCache<Tile, ImageBitmap>(96)
    private val one = Mutex()

    suspend fun load(context: Context, tile: Tile): ImageBitmap? = memory[tile] ?: withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "map/${tile.zoom}_${tile.x}_${tile.y}.png")
        // One at a time: the rules ask to go easy.
        val image = read(file) ?: one.withLock {
            fetch(tile, file)
            read(file)
        }
        image?.also { memory.put(tile, it) }
    }

    private fun read(file: File) = BitmapFactory.decodeFile(file.path)?.asImageBitmap()

    private fun fetch(tile: Tile, file: File) = try {
        val connection = URL("https://tile.openstreetmap.org/${tile.zoom}/${tile.x}/${tile.y}.png").openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "CarDeck/${BuildConfig.VERSION_NAME}")
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        try {
            val bytes = connection.inputStream.use { it.readBytes() }
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        Log.i("DeckMap", "no tile: $e")
        Unit
    }
}

/** The light map made dark: turned to grey, inverted and pressed into a dark range with a cool tint. */
private val Night = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -.203f, -.399f, -.078f, 0f, 189f,
            -.209f, -.411f, -.080f, 0f, 196f,
            -.227f, -.446f, -.087f, 0f, 218f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** On electricity, on the engine, and where nobody knows. */
private fun DeckColors.route(engine: Boolean?) = Color(
    when (engine) {
        false -> if (isDark) 0xFF5DE08A else 0xFF0B7A3E
        true -> if (isDark) 0xFFFFB547 else 0xFFB04A00
        null -> if (isDark) 0xFF7DB8FF else 0xFF1B5FB0
    },
)

/** Where a trip went, on the map, fitted to the room there is. The line alone without the internet. */
@Composable
internal fun TripMap(route: List<RoutePoint>, modifier: Modifier = Modifier) {
    val colors = DeckTheme.colors
    val context = LocalContext.current
    val unit = LocalDensity.current.density
    val what = stringResource(R.string.trip_map)
    BoxWithConstraints(
        modifier.clip(DeckTheme.style.tile).background(if (colors.isDark) Color(0xFF1A1D24) else Color(0xFFE9E7E2))
            .semantics { contentDescription = what },
    ) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val side = 256.0 * unit
        val view = remember(route, width, height, unit) { MapView(route, width.toDouble(), height.toDouble(), 32.0 * unit, side) }
        val images = remember { mutableStateMapOf<Tile, ImageBitmap>() }
        val tiles = view.tiles
        LaunchedEffect(tiles.map { it.first }) {
            for ((tile, _) in tiles) if (tile !in images) launch { Tiles.load(context, tile)?.let { images[tile] = it } }
        }
        Canvas(Modifier.fillMaxSize()) {
            // A pixel more, or there are seams.
            val size = IntSize(side.toInt() + 1, side.toInt() + 1)
            for ((tile, at) in tiles) images[tile]?.let {
                drawImage(it, dstOffset = at, dstSize = size, colorFilter = Night.takeIf { colors.isDark })
            }
            way(view.points, route, colors)
        }
        Words(
            stringResource(R.string.trip_map_credit),
            Modifier.align(Alignment.BottomEnd).background(colors.solid.copy(alpha = .8f), RoundedCornerShape(topStart = 8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            size = 13,
        )
    }
}

/** From the ring to the full dot. The way to a point has the colour of that point. */
private fun DrawScope.way(points: List<Offset>, route: List<RoutePoint>, colors: DeckColors) {
    val edge = if (colors.isDark) Color.Black else Color.White
    val runs = mutableListOf<Pair<Path, Color>>()
    for (i in 1..points.lastIndex) {
        if (i == 1 || route[i].engine != route[i - 1].engine) {
            runs += Path().apply { moveTo(points[i - 1].x, points[i - 1].y) } to colors.route(route[i].engine)
        }
        runs.last().first.lineTo(points[i].x, points[i].y)
    }
    fun line(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for ((path, _) in runs) drawPath(path, edge, style = line(9.dp.toPx()))
    for ((path, color) in runs) drawPath(path, color, style = line(5.dp.toPx()))
    val ends = listOf(points.first() to edge, points.last() to colors.text)
    for ((at, fill) in ends) {
        drawCircle(edge, 11.dp.toPx(), at)
        drawCircle(colors.text, 9.dp.toPx(), at)
        drawCircle(fill, 5.dp.toPx(), at)
    }
}

/** How much of [trip] was on electricity and how much on the engine; it is also what the colours of the map mean. */
@Composable
internal fun Shares(trip: Trip) {
    val electric = trip.electricKm ?: return
    val colors = DeckTheme.colors
    val share = if (trip.km > 0) (electric / trip.km).toFloat().coerceIn(0f, 1f) else return
    val percent = (share * 100).roundToInt()
    val parts = listOf(
        Triple(R.string.trip_km_electric, electric, percent) to false,
        Triple(R.string.trip_km_engine, trip.km - electric, 100 - percent) to true,
    )
    Column(Modifier.fillMaxWidth(), spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), spacedBy(3.dp)) {
            for ((part, engine) in parts) {
                val weight = if (engine) 1 - share else share
                if (part.third > 0) Spacer(Modifier.weight(weight).fillMaxHeight().background(colors.route(engine)))
            }
        }
        Row(Modifier.fillMaxWidth(), spacedBy(16.dp)) {
            for ((part, engine) in parts) {
                val (name, km, of) = part
                Row(Modifier.weight(1f), spacedBy(8.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(colors.route(engine), CircleShape))
                    Words(stringResource(name, oneDecimal(km, Locale.getDefault()), of), size = 18, bold = true)
                }
            }
        }
    }
}
