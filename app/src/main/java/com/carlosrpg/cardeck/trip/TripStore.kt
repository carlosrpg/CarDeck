package com.carlosrpg.cardeck.trip

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The trips that have ended and the one under way, in two files of [dir], and the way of each that has ended
 * in a file of its own. Off the main thread, one call at a time.
 */
internal class TripStore(dir: File) {
    private val list = SafeFile(File(dir, "trips.json"))
    private val open = SafeFile(File(dir, "trip-open.json"))
    private val routes = File(dir, "routes")
    private fun route(id: String) = SafeFile(File(routes, "$id.json"))

    /** A trip that cannot be read costs only itself, and the file is kept as `.bad`. */
    fun load(): List<Trip> {
        val json = list.read() ?: return emptyList()
        val all = json.optJSONArray("trips") ?: return emptyList<Trip>().also { list.keepBad() }
        val trips = List(all.length()) { all.optJSONObject(it)?.let(::tripFromJson) }
        if (null in trips) list.keepBad()
        return trips.filterNotNull().distinctBy { it.id }
    }

    /** False: not saved, and the file is as it was. */
    fun save(trips: List<Trip>) = list.write(JSONObject().put("version", 1).put("trips", JSONArray(trips.map { it.toJson() })))

    fun loadOpen(): OpenTrip? = open.read()?.let {
        try {
            OpenTrip.fromJson(it)
        } catch (_: JSONException) {
            open.keepBad()
            null
        }
    }

    fun saveOpen(trip: OpenTrip?) = if (trip == null) open.delete() else open.write(trip.toJson())

    fun loadRoute(id: String): List<RoutePoint> = try {
        route(id).read()?.let(::routeFromJson).orEmpty()
    } catch (_: JSONException) {
        emptyList()
    }

    fun saveRoute(id: String, route: List<RoutePoint>) = route.isEmpty() || route(id).write(route.toJson())

    /** Also what is left beside it of a write or a read that failed. */
    fun deleteRoute(id: String) {
        routes.listFiles { file -> file.name.startsWith("$id.") }?.forEach { it.delete() }
    }

    fun deleteRoutes() = routes.deleteRecursively()
}

/** As the file of the configuration: replaced in one move, and what cannot be read is kept beside it before anything takes its place. */
private class SafeFile(private val file: File) {
    private val bad = File(file.path + ".bad")
    private val tmp = File(file.path + ".tmp")

    /** The bad file is still the only copy. */
    private var unkept = false

    fun read(): JSONObject? {
        if (!file.exists()) return null
        // Once more after a moment: too many open files, for example, passes.
        val text = text() ?: run {
            Thread.sleep(AGAIN_MS)
            text()
        }
        return try {
            text?.let(::JSONObject)
        } catch (_: JSONException) {
            null
        }.also { if (it == null) keepBad() }
    }

    private fun text() = try {
        file.readText()
    } catch (_: IOException) {
        null
    }

    /** A copy: what is good in it is still there if the power goes now. */
    fun keepBad() {
        unkept = try {
            if (file.exists()) {
                Files.copy(file.toPath(), bad.toPath(), REPLACE_EXISTING)
                RandomAccessFile(bad, "rw").use { it.fd.sync() }
            }
            false
        } catch (_: IOException) {
            true
        }
    }

    fun write(json: JSONObject): Boolean {
        if (unkept) keepBad()
        if (unkept) return false
        return try {
            file.absoluteFile.parentFile?.mkdirs()
            tmp.outputStream().use {
                it.write(json.toString().toByteArray())
                // The car cuts the power without notice.
                it.fd.sync()
            }
            Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            true
        } catch (_: IOException) {
            false
        }
    }

    fun delete() = !file.exists() || file.delete()

    private companion object {
        const val AGAIN_MS = 300L
    }
}

private fun Trip.toJson() = JSONObject().put("id", id).put("start", startMs).put("end", endMs).put("km", km).put("driving", drivingMs)
    .putOpt("from", from).putOpt("to", to).putOpt("kwh", kwh).putOpt("litres", litres).putOpt("kwhPer100", kwhPer100)
    .putOpt("kmPerL", kmPerL).putOpt("electricKm", electricKm).putOpt("max", maxKmh).putOpt("cost", cost).put("speeds", speeds.toJson())

private fun tripFromJson(json: JSONObject): Trip? = try {
    Trip(
        json.getString("id"), json.getLong("start"), json.getLong("end"), json.getDouble("km"), json.getLong("driving"),
        json.text("from"), json.text("to"), json.double("kwh"), json.double("litres"), json.double("kwhPer100"), json.double("kmPerL"),
        json.double("electricKm"), json.long("max")?.toInt(), json.double("cost"), json.getJSONArray("speeds").toFloats(),
    )
} catch (_: JSONException) {
    null
}

private fun JSONObject.text(key: String) = if (has(key)) getString(key) else null
