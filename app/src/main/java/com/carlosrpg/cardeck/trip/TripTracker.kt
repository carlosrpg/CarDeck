package com.carlosrpg.cardeck.trip

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What a counter of the car went up by. The car starts some of them again (at each start, or when the driver clears it), and a reading
 * can be wrong once: a fall, or more than can be, only counts when the next reading goes on from it.
 */
internal class Counter(var last: Double? = null, var total: Double = 0.0) {
    private var odd: Double? = null

    /** That it can have gone up by since [last]: it grows until there is a reading again. */
    private var room = 0.0

    /** [more]: that it can have gone up by since the last look, but for its [rounding]. [value] null: it was not read. */
    fun read(value: Double?, more: Double, rounding: Double) {
        room += more
        if (value == null) return
        val most = room + rounding
        val step = value - (last ?: value)
        val before = odd
        if (step !in 0.0..most && (before == null || value - before !in 0.0..most)) {
            odd = value
            return
        }
        // Started again, it counts from 0. After a jump nobody knows what was in between.
        if (step in 0.0..most) total += step else if (step < 0 && value <= most) total += value
        odd = null
        room = 0.0
        last = value
    }
}

/** The part of a trip, in its km, over which a value was read. One that came late or went away does not speak for the trip. */
internal class Span(var from: Double? = null, var to: Double = 0.0) {
    fun read(km: Double) {
        if (from == null) from = km
        to = km
    }

    fun covers(km: Double) = from.let { it != null && it <= slack(km) } && km - to <= slack(km)
}

/** How much of a trip may go unseen without its figures being called unknown. */
private fun slack(km: Double) = maxOf(1.0, km * .05)

/** The trip under way, with all that is needed to go on with it after the process was killed. */
internal class OpenTrip(val startMs: Long) {
    var lastMs = startMs

    /** The last look at which the car was on. */
    private var onMs = startMs

    /** When the ignition went off; null while it is on. */
    var parkedMs: Long? = null
    var drivingMs = 0L
    var maxKmh: Int? = null
    private var lastKmh = 0
    private var run = Counter()
    private var odometer = Counter()

    /** By the speed and the time, for a car that gives no distance. */
    private var speedKm = 0.0
    private var fuel = Counter()
    private var fuelSpan = Span()

    /** km with the engine running, and those over which nobody can say. */
    private var engineKm = 0.0
    private var blindKm = 0.0
    private var engineOn: Boolean? = null

    /** The battery's, in %: the last reading, what was used less what came back, and of that what came with the engine running. */
    private var charge: Double? = null
    private var chargeSpan = Span()
    private var fine = false
    private var usedPct = 0.0
    private var enginePct = 0.0

    /** The lowest charge since the car stands with the engine off, to tell a plug by; null while it does not. */
    private var low: Double? = null
    private var stillMs = 0L

    /** Where it went. Empty without a position. */
    var route = emptyList<RoutePoint>()
        private set

    /** km/h at every [step] km. */
    private var speeds = emptyList<Float>()
    private var step = .1

    /** What the counter of the ignition cycle showed when the trip before this one ended. */
    var carriedRunKm: Double? = null
    val runKm get() = run.last

    /** The finer counter, unless the odometer, in whole km, says that it missed some. */
    val km
        get() = when {
            run.total > 0 && odometer.total <= run.total + 2 -> run.total
            odometer.total > 0 -> odometer.total
            else -> speedKm
        }
    val hasMoved get() = km > 0 || drivingMs > 0

    fun park(r: TripReading) {
        // A head unit that has just started again can say "off" on the move, before the car has sent it anything.
        val most = MAX_KMH * (r.timeMs - lastMs).coerceAtLeast(0) / HOUR_MS
        odometer.read(null, most, 1.5)
        run.read(null, most, .5)
        if (parkedMs == null) parkedMs = r.timeMs
        lastKmh = 0
        engineOn = false
        lastMs = r.timeMs
    }

    fun drive(r: TripReading) {
        val gap = (r.timeMs - lastMs).coerceAtLeast(0)
        val seen = parkedMs == null && gap <= SEEN_MS
        val before = km
        val away = (r.timeMs - onMs).coerceAtLeast(0)
        parkedMs = null
        lastMs = r.timeMs
        onMs = r.timeMs
        val most = MAX_KMH * gap / HOUR_MS
        odometer.read(r.odometerKm, most, 1.5)
        // The trip has what its ignition cycle counted before the head unit was up, but not more than that takes, nor what the
        // counter still shows of the trip before.
        if (run.last == null && r.runKm != null) run = Counter(r.runKm, if (r.runKm > LATE_KM || r.runKm == carriedRunKm) 0.0 else r.runKm)
        run.read(r.runKm, most, .5)
        val speed = r.speedKmh?.takeIf { it in 0..MAX_KMH }
        if (seen && speed != null) speedKm += (speed + lastKmh) / 2.0 * gap / HOUR_MS
        val driven = (km - before).coerceAtLeast(0.0)
        val moving = (speed ?: 0) > 0 || driven > 0
        when {
            seen -> if (moving || lastKmh > 0) drivingMs += gap
            // Nobody looked: at the pace of the trip so far, which leaves its average as it was.
            driven > 0 -> drivingMs += if (before > 0 && drivingMs > 0) minOf(away, (driven / before * drivingMs).toLong()) else away
        }
        stillMs = if (moving) 0 else stillMs + gap
        lastKmh = speed ?: 0
        if (speed != null) maxKmh = maxOf(speed, maxKmh ?: 0)
        if (!seen || r.engineOn == null) blindKm += driven else if (r.engineOn) engineKm += driven
        r.fuelL?.let {
            fuel.read(it, 0.0, MAX_FUEL_STEP_L)
            fuelSpan.read(km)
        }
        if (r.charge != null && (r.fine || !fine)) charge(r.charge, r.fine, seen, r.engineOn == true)
        engineOn = r.engineOn
        if (speed != null) draw(speed.toFloat())
    }

    /** Where the car is now. Not while it is parked: there a position wanders. */
    fun at(lat: Double, lon: Double, accuracyM: Float) {
        if (parkedMs != null || accuracyM > ACCURATE_M) return
        val point = RoutePoint(lat, lon, engineOn)
        if (route.lastOrNull().let { it != null && metres(it, point) < STEP_M }) return
        route = route + point
        if (route.size > MAX_POINTS) route = route.simplifiedTo(MAX_POINTS / 2)
    }

    /** What goes in while the car stands with the engine off, or while nobody looked, is a plug's if more than the gauge settling. */
    private fun charge(now: Double, isFine: Boolean, seen: Boolean, engineNow: Boolean) {
        // The finer gauge goes on from where it is: the other's reading is no beginning for it.
        val was = charge.takeIf { isFine == fine }
        if (isFine != fine) low = null
        fine = isFine
        charge = now
        chargeSpan.read(km)
        if (was == null) return
        val rise = now - was
        if (!seen && engineOn != true && rise >= plugPct) {
            low = low?.plus(rise)
            return
        }
        usedPct -= rise
        if (engineOn == true) enginePct += rise
        if (stillMs > SETTLE_MS && !engineNow && engineOn != true) low = minOf(low ?: was, now) else {
            usedPct += climbed(was)
            low = null
        }
    }

    private val plugPct get() = if (fine) 1.0 else 2.0
    private fun climbed(now: Double?) = low?.let { (now ?: it) - it }?.takeIf { it >= plugPct } ?: 0.0

    private fun draw(kmh: Float) {
        while (speeds.size * step <= km) {
            speeds = speeds + kmh
            if (speeds.size > MAX_SPEEDS) {
                speeds = speeds.chunked(2) { it.average().toFloat() }
                step *= 2
            }
        }
    }

    fun toTrip(endMs: Long): Trip {
        val km = km
        val kwhPerPct = BATTERY_KWH / 100
        val kwh = ((usedPct + climbed(charge)) * kwhPerPct).takeIf { chargeSpan.covers(km) }
        val litres = fuel.total.takeIf { fuelSpan.covers(km) }
        val engineKm = engineKm.takeIf { blindKm <= slack(km) }?.coerceAtMost(km)
        val electricKm = engineKm?.let { km - it }
        // What the engine put in is driven on later: it is the engine's distance, and no use of the battery's own. Whole percents are too
        // coarse to tell them apart.
        val charged = (enginePct * kwhPerPct).takeIf { fine || engineKm == 0.0 }
        val rate = if (kwh == null || charged == null || electricKm == null || electricKm < MIN_RATE_KM) null
        else (kwh + charged) / electricKm * 100
        val fuelKm = if (engineKm == null || charged == null) null
        else engineKm + charged / (rate?.takeIf { it in OWN_KWH_PER_100 } ?: USUAL_KWH_PER_100) * 100
        val perLitre = if (litres == null || litres < MIN_RATE_L || fuelKm == null || fuelKm < MIN_RATE_KM) null else fuelKm / litres
        return Trip(
            startMs.toString(), startMs, maxOf(startMs, endMs), km, drivingMs, kwh = kwh, litres = litres, kwhPer100 = rate,
            kmPerL = perLitre, electricKm = electricKm, maxKmh = maxKmh, speeds = speeds,
        )
    }

    fun toJson(): JSONObject = JSONObject().put("start", startMs).put("last", lastMs).put("on", onMs).putOpt("parked", parkedMs)
        .put("driving", drivingMs).putOpt("max", maxKmh).put("lastKmh", lastKmh).put("speedKm", speedKm)
        .putOpt("runLast", run.last).put("run", run.total).putOpt("odometerLast", odometer.last).put("odometer", odometer.total)
        .putOpt("fuelLast", fuel.last).put("fuel", fuel.total).putOpt("fuelFrom", fuelSpan.from).put("fuelTo", fuelSpan.to)
        .put("engineKm", engineKm).put("blindKm", blindKm).putOpt("engineOn", engineOn)
        .putOpt("charge", charge).put("fine", fine).putOpt("chargeFrom", chargeSpan.from).put("chargeTo", chargeSpan.to)
        .put("used", usedPct).put("enginePct", enginePct).putOpt("low", low).put("still", stillMs)
        .put("speeds", speeds.toJson()).put("step", step).put("route", route.toJson())

    companion object {
        /** The J7 PHEV's, as sold. shortcut: not measured on this car; learn it from the car if its trips show another. */
        const val BATTERY_KWH = 18.3

        /** Of a position, and how far apart two are worth keeping. */
        const val ACCURATE_M = 50f
        const val STEP_M = 15.0
        const val MAX_POINTS = 2_000

        /** Longer between two looks, and nobody saw what the car did. */
        const val SEEN_MS = 10_000L

        /** The head unit takes a while to start: what the cycle has counted by then. */
        const val LATE_KM = 1.0

        /** Between two readings; this is only to tell a wrong one. */
        const val MAX_FUEL_STEP_L = 10.0

        /** Braking's last bit can show this long after the car stopped. */
        const val SETTLE_MS = 6_000L
        const val MAX_KMH = 300
        const val MAX_SPEEDS = 40
        const val HOUR_MS = 3_600_000.0

        /** Below these a rate is mostly the rounding of the counters. */
        const val MIN_RATE_KM = 1.0
        const val MIN_RATE_L = .3

        /** To value the engine's charge in km: the trip's own rate where it can be this car's, else what this car usually takes. */
        val OWN_KWH_PER_100 = 10.0..25.0
        const val USUAL_KWH_PER_100 = 16.5

        @Throws(JSONException::class)
        fun fromJson(json: JSONObject) = OpenTrip(json.getLong("start")).apply {
            lastMs = json.getLong("last")
            onMs = json.getLong("on")
            parkedMs = json.long("parked")
            drivingMs = json.getLong("driving")
            maxKmh = json.long("max")?.toInt()
            lastKmh = json.optInt("lastKmh")
            speedKm = json.getDouble("speedKm")
            run = Counter(json.double("runLast"), json.getDouble("run"))
            odometer = Counter(json.double("odometerLast"), json.getDouble("odometer"))
            fuel = Counter(json.double("fuelLast"), json.getDouble("fuel"))
            fuelSpan = Span(json.double("fuelFrom"), json.getDouble("fuelTo"))
            engineKm = json.getDouble("engineKm")
            blindKm = json.getDouble("blindKm")
            engineOn = if (json.has("engineOn")) json.getBoolean("engineOn") else null
            charge = json.double("charge")
            fine = json.getBoolean("fine")
            chargeSpan = Span(json.double("chargeFrom"), json.getDouble("chargeTo"))
            usedPct = json.getDouble("used")
            enginePct = json.getDouble("enginePct")
            low = json.double("low")
            stillMs = json.optLong("still")
            speeds = json.getJSONArray("speeds").toFloats()
            step = json.getDouble("step").also { if (it <= 0) throw JSONException("step") }
            // Not there before 0.1.3.
            route = json.optJSONObject("route")?.let(::routeFromJson).orEmpty()
        }
    }
}

internal fun JSONObject.double(key: String) = optDouble(key).takeIf { it.isFinite() }
internal fun JSONObject.long(key: String) = if (has(key)) getLong(key) else null

/** Whole km/h: it is only a line. */
internal fun List<Float>.toJson() = JSONArray(map { Math.round(it) })
internal fun JSONArray.toFloats() = List(length()) { getInt(it).toFloat() }

/**
 * Makes trips of the looks at the car. Pure. A trip begins with the ignition, or with a car that moves whatever the ignition says, and
 * ends where the car was parked for [END_MS]; the ignition back on before that goes on with it. A silence as long as that (the head
 * unit was off, the app was killed) ends it at the last look.
 *
 * shortcut: what was driven in such a silence is in no trip, and after a clock put forward as much, up to [OpenTrip.LATE_KM] is in two.
 * Nobody saw how long those km took; tell the ignition cycles apart if the trips of the car show either.
 */
internal class TripTracker {
    var open: OpenTrip? = null
    private var carriedRunKm: Double? = null
    private var odometerKm: Double? = null

    /** The trip that this look has ended; null also when it was none worth keeping. */
    fun read(r: TripReading): Trip? {
        val moved = odometerKm.let { it != null && r.odometerKm != null && r.odometerKm > it }
        r.odometerKm?.let { odometerKm = it }
        val done = end(r.timeMs)
        val on = (r.speedKmh ?: 0) > 0 || moved || (r.ignitionOn ?: return done)
        val trip = open ?: if (on) OpenTrip(r.timeMs).also {
            it.carriedRunKm = carriedRunKm
            open = it
        } else return done
        if (on) trip.drive(r) else trip.park(r)
        return done
    }

    /** Ends a trip that has been parked, or without an answer of the car, for long enough. */
    fun end(nowMs: Long): Trip? {
        val trip = open ?: return null
        val since = trip.parkedMs ?: trip.lastMs
        // A clock that is put back by more than a little says nothing about how long it was.
        if (nowMs - since in -OpenTrip.SEEN_MS until END_MS) return null
        open = null
        carriedRunKm = trip.runKm
        return trip.toTrip(since).takeIf { it.km >= MIN_KM || it.drivingMs >= MIN_DRIVING_MS }
    }

    companion object {
        const val END_MS = 10 * 60_000L

        /** Less than both: the car was only switched on, or put in its place. */
        const val MIN_KM = .1
        const val MIN_DRIVING_MS = 60_000L
    }
}
