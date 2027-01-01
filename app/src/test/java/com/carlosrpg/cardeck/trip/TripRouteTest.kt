package com.carlosrpg.cardeck.trip

import com.carlosrpg.cardeck.car.Position
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.json.JSONObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class TripRouteTest {
    @TempDir lateinit var dir: File
    private val scope = CoroutineScope(Dispatchers.Default)

    @AfterEach
    fun stop() = scope.cancel()

    /** North, 20 m a step. */
    private fun north(steps: Int, engine: Boolean? = false) = RoutePoint(-23.5 + steps * .00018, -46.6, engine)

    @Test
    fun `a straight road keeps its ends, a bend its corner, and the engine its two points`() {
        val straight = List(50) { north(it) }
        assertThat(straight.simplified(5.0)).containsExactly(straight.first(), straight.last()).inOrder()
        val bend = straight + List(50) { RoutePoint(straight.last().lat, -46.6 + (it + 1) * .0002, false) }
        assertThat(bend.simplified(5.0)).containsExactly(bend.first(), straight.last(), bend.last()).inOrder()
        val hybrid = List(50) { north(it, engine = it >= 20) }
        assertThat(hybrid.simplifiedTo(3)).containsExactly(hybrid[0], hybrid[19], hybrid[20], hybrid[49]).inOrder()
        assertThat(metres(north(0), north(1))).isWithin(.1).of(20.0)
    }

    @Test
    fun `a route reads back, and a broken one is refused`() {
        val route = listOf(north(0), north(5, true), north(9, null))
        val read = routeFromJson(JSONObject(route.toJson().toString()))
        assertThat(read.map { it.engine }).containsExactly(false, true, null).inOrder()
        for ((a, b) in route.zip(read)) assertThat(metres(a, b)).isLessThan(1.5)
        assertThrows<JSONException> { routeFromJson(JSONObject("{\"at\": [1, 2, 3], \"engine\": \"1\"}")) }
    }

    @Test
    fun `the way is kept with the engine's state, survives a kill, and goes with the trip`() = runBlocking<Unit> {
        var clock = 0L
        var next: TripReading? = null
        fun recorder() = TripRecorder(TripStore(dir), scope, { next }, { TripPrices() }, now = { clock })
        suspend fun TripRecorder.look(at: Long, on: Boolean, engine: Boolean = false) {
            clock = at
            next = TripReading(at, on, if (on) 60 else 0, runKm = at / 60_000.0, engineOn = engine)
            step()
        }

        suspend fun TripRecorder.at(p: RoutePoint, accuracy: Float = 5f) = at(Position(p.lat, p.lon, accuracy))
        val first = recorder()
        first.at(north(0))
        first.look(2_000, true)
        first.at(north(1))
        first.at(north(1))
        first.at(north(40), accuracy = 200f)
        first.look(34_000, true, engine = true)
        first.at(north(2))
        first.look(66_000, true, engine = true)

        val again = recorder()
        again.look(70_000, true)
        again.at(north(3))
        assertThat(again.route("2000").map { it.engine }).containsExactly(false, true, false).inOrder()
        again.look(80_000, false)
        again.at(north(30))
        again.look(80_000 + TripTracker.END_MS, false)
        assertThat(again.state.value.trips.single().id).isEqualTo("2000")
        assertThat(recorder().route("2000")).hasSize(3)
        assertThat(again.route("1")).isEmpty()

        again.delete("2000")
        withTimeout(10_000) { again.state.first { it.trips.isEmpty() } }
        assertThat(again.route("2000")).isEmpty()
        assertThat(File(dir, "routes").exists()).isFalse()
    }

    @Test
    fun `the map shows all of the route, as close as it can`() {
        val route = listOf(RoutePoint(-23.5614, -46.656), RoutePoint(-23.55, -46.63))
        val view = MapView(route, 800.0, 360.0, 32.0, 256.0)
        for (p in view.points) {
            assertThat(p.x).isIn(com.google.common.collect.Range.closed(32f, 768f))
            assertThat(p.y).isIn(com.google.common.collect.Range.closed(32f, 328f))
        }
        val spread = maxOf((view.points[1].x - view.points[0].x) / 736, (view.points[0].y - view.points[1].y) / 296)
        assertThat(spread).isGreaterThan(.5f)
        // The tiles cover all of it.
        assertThat(view.tiles.minOf { it.second.x }).isAtMost(0)
        assertThat(view.tiles.maxOf { it.second.x } + 256).isAtLeast(800)
        // One place only: no zoom is too close, and it is in the middle.
        val point = MapView(listOf(route[0], route[0]), 800.0, 360.0, 32.0, 256.0)
        assertThat(point.zoom).isEqualTo(17)
        assertThat(point.points[0].x).isWithin(.1f).of(400f)
        // The known tile of the centre of São Paulo, by the formula of OpenStreetMap.
        val (x, y) = route[0].mercator()
        assertThat((x * 4096).toInt() to (y * 4096).toInt()).isEqualTo(1517 to 2323)
    }
}
