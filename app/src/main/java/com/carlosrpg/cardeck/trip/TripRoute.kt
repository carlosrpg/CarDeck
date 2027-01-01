package com.carlosrpg.cardeck.trip

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A place on the way, in degrees. [engine]: whether the combustion engine ran on the way to here; null: nobody knows. */
data class RoutePoint(val lat: Double, val lon: Double, val engine: Boolean? = null)

private const val DEGREE_M = 111_195.0

/** Flat metres around [origin]: plenty for a trip. */
private class Flat(private val origin: RoutePoint) {
    private val across = DEGREE_M * cos(Math.toRadians(origin.lat))
    fun x(p: RoutePoint) = (p.lon - origin.lon) * across
    fun y(p: RoutePoint) = (p.lat - origin.lat) * DEGREE_M
}

internal fun metres(a: RoutePoint, b: RoutePoint) = Flat(a).run { hypot(x(b), y(b)) }

/**
 * Douglas-Peucker: without the points that are closer than [tolerance] metres to the line between their neighbours. The two points
 * beside a change of [RoutePoint.engine] stay, so that the colour changes where it did. Not recursive: a long trip is no deep stack.
 */
internal fun List<RoutePoint>.simplified(tolerance: Double): List<RoutePoint> {
    if (size < 3) return this
    val keep = BooleanArray(size) {
        it == 0 || it == lastIndex || this[it].engine != this[it - 1].engine || this[it].engine != this[it + 1].engine
    }
    val flat = Flat(first())
    val x = DoubleArray(size) { flat.x(this[it]) }
    val y = DoubleArray(size) { flat.y(this[it]) }
    val open = ArrayDeque(indices.filter { keep[it] }.zipWithNext())
    while (open.isNotEmpty()) {
        val (from, to) = open.removeLast()
        val dx = x[to] - x[from]
        val dy = y[to] - y[from]
        val long = sqrt(dx * dx + dy * dy)
        fun off(i: Int) =
            if (long < 1e-6) hypot(x[i] - x[from], y[i] - y[from]) else abs(dx * (y[from] - y[i]) - (x[from] - x[i]) * dy) / long
        val worst = (from + 1 until to).maxByOrNull(::off) ?: continue
        if (off(worst) <= tolerance) continue
        keep[worst] = true
        open.add(from to worst)
        open.add(worst to to)
    }
    return filterIndexed { i, _ -> keep[i] }
}

/** Ever coarser, until there are at most [most]; more only when the engine went on and off more often than that. */
internal fun List<RoutePoint>.simplifiedTo(most: Int): List<RoutePoint> {
    var tolerance = 5.0
    var all = simplified(tolerance)
    while (all.size > most && tolerance < 1e6) {
        tolerance *= 2
        all = simplified(tolerance)
    }
    return all
}

/** About a metre is enough: whole hundred thousandths of a degree, and a letter a point for the engine. */
internal fun List<RoutePoint>.toJson(): JSONObject =
    JSONObject().put("at", JSONArray(flatMap { listOf(Math.round(it.lat * 1e5), Math.round(it.lon * 1e5)) }))
        .put("engine", joinToString("") { if (it.engine == null) "-" else if (it.engine) "1" else "0" })

@Throws(JSONException::class)
internal fun routeFromJson(json: JSONObject): List<RoutePoint> {
    val at = json.getJSONArray("at")
    val engine = json.getString("engine")
    if (at.length() != engine.length * 2) throw JSONException("route")
    return engine.mapIndexed { i, c ->
        RoutePoint(at.getLong(2 * i) / 1e5, at.getLong(2 * i + 1) / 1e5, if (c == '-') null else c == '1')
    }
}
