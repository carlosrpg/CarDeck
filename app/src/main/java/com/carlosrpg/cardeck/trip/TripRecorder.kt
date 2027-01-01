package com.carlosrpg.cardeck.trip

import android.util.Log
import com.carlosrpg.cardeck.car.Position
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Records the trips for as long as it is let [run], whether or not the deck is open: every 2 s while the ignition is on, else a short
 * look every 10 s. It only reads, asks for a position only while the car is driven, and holds nothing awake: when the head unit sleeps
 * or is off, so is this.
 */
internal class TripRecorder(
    private val store: TripStore, private val scope: CoroutineScope,
    /** Null: the car does not answer. */
    private val look: suspend (nowMs: Long) -> TripReading?,
    private val prices: suspend () -> TripPrices,
    private val now: () -> Long = System::currentTimeMillis,
    private val positions: Flow<Position> = emptyFlow(),
) {
    private val _state = MutableStateFlow(TripsState())
    val state: StateFlow<TripsState> = _state.asStateFlow()

    private val driven = MutableStateFlow(false)

    /** Guards all below. */
    private val lock = Mutex()
    private val tracker = TripTracker()
    private var trips = emptyList<Trip>()
    private var loaded = false

    /** The list on the disk is older than [trips]. */
    private var unsaved = false

    /** The way of a trip that has ended, until the disk has it. */
    private var unsavedRoute: Pair<String, List<RoutePoint>>? = null

    /** What the disk has of the trip under way: one that has ended must not come back from there. */
    private var savedOpen: OpenTrip? = null
    private var savedParkedMs: Long? = null
    private var openSavedMs = 0L

    suspend fun run() {
        withContext(Dispatchers.IO) {
            launch { driven.collectLatest { if (it) positions.collect(::at) } }
            while (true) {
                val wait = try {
                    step()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Android's JSONException is no RuntimeException.
                    IDLE_MS.also { Log.w(TAG, "a look failed", e) }
                } catch (e: LinkageError) {
                    // Vendor class mismatch on the device.
                    IDLE_MS.also { Log.w(TAG, "a look failed", e) }
                }
                delay(wait)
            }
        }
    }

    suspend fun at(position: Position) = lock.withLock { tracker.open?.at(position.lat, position.lon, position.accuracyM) ?: Unit }

    /** Where the trip went; empty when nobody knows. */
    suspend fun route(id: String): List<RoutePoint> = withContext(Dispatchers.IO) {
        lock.withLock {
            load()
            tracker.open?.takeIf { it.startMs.toString() == id }?.route ?: unsavedRoute?.takeIf { it.first == id }?.second
                ?: store.loadRoute(id)
        }
    }

    /** The deck's own list, not the trip under way. */
    fun clear() = edit { emptyList() }

    fun delete(id: String) = edit { all -> all.filter { it.id != id } }

    private fun edit(change: (List<Trip>) -> List<Trip>) {
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                load()
                val gone = trips.map { it.id }.toSet()
                trips = change(trips)
                unsaved = !store.save(trips)
                // Where the driver went is not kept longer than the trip.
                if (trips.isEmpty()) store.deleteRoutes() else (gone - trips.map { it.id }.toSet()).forEach(store::deleteRoute)
                if (trips.none { it.id == unsavedRoute?.first }) unsavedRoute = null
                publish()
            }
        }
    }

    /** One look at the car; how long to wait for the next. */
    suspend fun step(): Long {
        // What is kept shows at once, also when the car does not answer.
        lock.withLock { if (!loaded) { load(); publish() } }
        val reading = look(now())
        return lock.withLock {
            val before = tracker.open
            val done = if (reading == null) tracker.end(now()) else tracker.read(reading)
            if (done != null) {
                val priced = done.copy(cost = prices().cost(done.litres, done.kwh))
                val all = (trips.filter { it.id != done.id } + priced).sortedBy { it.startMs }
                trips = all.takeLast(MAX_TRIPS)
                all.dropLast(MAX_TRIPS).forEach { store.deleteRoute(it.id) }
                unsaved = true
                unsavedRoute = done.id to before?.route.orEmpty().simplifiedTo(OpenTrip.MAX_POINTS)
            }
            if (unsaved) unsaved = !store.save(trips)
            unsavedRoute?.let { (id, route) -> if (store.saveRoute(id, route)) unsavedRoute = null }
            val open = tracker.open
            val driving = open != null && open.parkedMs == null
            driven.value = driving
            val due = open !== savedOpen || open?.parkedMs != savedParkedMs || driving && now() - openSavedMs !in 0 until SAVE_MS
            // The file of a trip that ended is the only copy until the list has it.
            if (due && !unsaved && unsavedRoute == null && store.saveOpen(open)) {
                savedOpen = open
                savedParkedMs = open?.parkedMs
                openSavedMs = now()
            }
            publish()
            if (driving) DRIVING_MS else IDLE_MS
        }
    }

    private fun load() {
        if (loaded) return
        trips = store.load().sortedBy { it.startMs }
        tracker.open = store.loadOpen()
        savedOpen = tracker.open
        savedParkedMs = savedOpen?.parkedMs
        loaded = true
    }

    private suspend fun publish() {
        // Switched on, but it has not gone anywhere: the last trip is still what there is to see.
        val current = tracker.open?.takeIf { it.hasMoved }?.let { it.toTrip(it.parkedMs ?: it.lastMs) }
        _state.value = TripsState(ready = true, current = current?.copy(cost = prices().cost(current.litres, current.kwh)), trips = trips)
    }

    companion object {
        private const val TAG = "DeckTrips"
        const val DRIVING_MS = 2_000L
        const val IDLE_MS = 10_000L

        /** What a kill in mid-trip may cost of the time and the line; the counters go on from the car's own. */
        const val SAVE_MS = 30_000L

        /** More than a year of several a day, in about a megabyte. */
        const val MAX_TRIPS = 2_000
    }
}
