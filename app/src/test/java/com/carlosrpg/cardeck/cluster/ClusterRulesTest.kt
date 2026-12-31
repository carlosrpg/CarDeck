package com.carlosrpg.cardeck.cluster

import com.carlosrpg.cardeck.cluster.ClusterEvent.Failed
import com.carlosrpg.cardeck.cluster.ClusterEvent.GaveBack
import com.carlosrpg.cardeck.cluster.ClusterEvent.Looked
import com.carlosrpg.cardeck.cluster.ClusterEvent.NotDrawn
import com.carlosrpg.cardeck.cluster.ClusterEvent.Recovered
import com.carlosrpg.cardeck.cluster.ClusterEvent.Retry
import com.carlosrpg.cardeck.cluster.ClusterEvent.Tap
import com.carlosrpg.cardeck.cluster.ClusterStep.Ask
import com.carlosrpg.cardeck.cluster.ClusterStep.CloseWaze
import com.carlosrpg.cardeck.cluster.ClusterStep.Draw
import com.carlosrpg.cardeck.cluster.ClusterStep.Forget
import com.carlosrpg.cardeck.cluster.ClusterStep.GiveBack
import com.carlosrpg.cardeck.cluster.ClusterStep.Remember
import com.carlosrpg.cardeck.cluster.ClusterStep.Start
import com.carlosrpg.cardeck.model.CLUSTER_SIDE
import com.carlosrpg.cardeck.model.CLUSTER_WIDGETS
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.ClusterView.CAR
import com.carlosrpg.cardeck.model.ClusterView.GOOGLE_MAPS
import com.carlosrpg.cardeck.model.ClusterView.WAZE
import com.carlosrpg.cardeck.model.ClusterView.WIDGETS
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ClusterRulesTest {
    private var state = ClusterState()

    /** The maps are open on the centre screen. */
    private val centre = CLUSTER_APPS.values.map { ClusterWindow("${it.packageName}/.Main", it.packageName, 0) }
    private val free = Look(2, connected = true, centre, installed = CLUSTER_APPS.keys, added = centre.map { it.packageName }.toSet())
    private val widgets = ClusterWindow("CarDeck cluster", "com.carlosrpg.cardeck", 2)
    private fun there(view: ClusterView) = CLUSTER_APPS.getValue(view).let { ClusterWindow(it.window, it.packageName, 2) }
    private fun Look.with(vararg more: ClusterWindow) = copy(windows = windows!! + more)

    private fun on(event: ClusterEvent, now: Long = 0) = state.on(event, now).let { (next, steps) ->
        state = next
        steps
    }

    private fun put(view: ClusterView) {
        on(Tap(view, 0))
        on(Looked(free), 100)
        if (view != WIDGETS) on(Looked(free.with(there(view))), 1_000)
        assertThat(state.phase).isEqualTo(Phase.ON)
    }

    @Test
    fun `a tap sends nothing before the cluster has been looked at, then the view is asked for before the map opens`() {
        assertThat(on(Tap(WAZE, 0))).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.CHECKING)
        assertThat(on(Looked(free), 100)).containsExactly(Remember, Draw, Ask, Start(WAZE)).inOrder()
        assertThat(state.phase).isEqualTo(Phase.OPENING)
        assertThat(on(Looked(free.with(there(WAZE))), 2_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
    }

    @Test
    fun `the view is not asked for again when it is up, because a second request ends it`() {
        put(WAZE)
        assertThat(on(Tap(WAZE, 2_000))).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        on(Tap(GOOGLE_MAPS, 2_000))
        assertThat(on(Looked(free.with(there(WAZE))), 2_100)).containsExactly(Remember, Draw, Start(GOOGLE_MAPS), CloseWaze).inOrder()
        on(Tap(WIDGETS, 3_000))
        assertThat(on(Looked(free), 3_100)).containsExactly(Remember, Draw).inOrder()
    }

    @Test
    fun `the car's own panel can be chosen in every phase, and also when another app has the cluster`() {
        val all = listOf(GiveBack, CloseWaze)
        assertThat(on(Tap(CAR, 0))).containsAtLeastElementsIn(all)
        for (phase in Phase.entries) {
            state = ClusterState(WAZE, phase, WAZE)
            assertThat(on(Tap(CAR, 0))).containsAtLeastElementsIn(all)
            assertThat(state.drawsWidgets(overMap = true)).isFalse()
            assertThat(on(GaveBack(sent = true))).containsExactly(Forget)
            assertThat(state).isEqualTo(ClusterState())
        }
    }

    @Test
    fun `the car's own panel is asked for until the request goes out`() {
        put(WIDGETS)
        on(Tap(CAR, 1_000))
        assertThat(on(GaveBack(sent = false))).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.LEAVING)
        assertThat(on(Retry, 2_000)).containsExactly(GiveBack)
        // A map now would open behind the car's panel: the request that is due comes first.
        assertThat(on(Tap(WAZE, 2_500), 2_500)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.LEAVING)
        assertThat(on(GaveBack(sent = true))).containsExactly(Forget)
        assertThat(state.phase).isEqualTo(Phase.CAR)
        on(Tap(WAZE, 3_000), 3_000)
        assertThat(on(Looked(free), 3_100)).contains(Ask)
        state = ClusterState()
        assertThat(on(Looked(free), 3_000)).isEmpty()
    }

    @Test
    fun `what stands in the way is said, and the car is asked nothing`() {
        fun refused(view: ClusterView, look: Look): Problem? {
            state = ClusterState()
            on(Tap(view, 0))
            // It may be over in a moment.
            assertThat(on(Looked(look), 1_000)).isEmpty()
            assertThat(state.phase).isEqualTo(Phase.CHECKING)
            assertThat(on(Looked(look), 3_000)).isEmpty()
            assertThat(state.phase).isEqualTo(Phase.CAR)
            return state.problem
        }
        assertThat(refused(WAZE, free.copy(installed = setOf(GOOGLE_MAPS)))).isEqualTo(Problem.NO_APP)
        assertThat(refused(WIDGETS, free.copy(display = null))).isEqualTo(Problem.NO_DISPLAY)
        assertThat(refused(WIDGETS, free.copy(windows = null))).isEqualTo(Problem.CANNOT_SEE)
        assertThat(refused(WIDGETS, free.copy(connected = false))).isEqualTo(Problem.NO_ANSWER)
        assertThat(refused(WAZE, free.copy(windows = centre.drop(1)))).isEqualTo(Problem.NOT_OPEN)
        assertThat(refused(WAZE, free.with(there(WAZE)))).isEqualTo(Problem.MAP_TAKEN)
        assertThat(refused(WAZE, free.with(ClusterWindow("QuickSettings cluster widgets", QUICK_SETTINGS, 2)))).isEqualTo(Problem.TAKEN)
        assertThat(state.by).isEqualTo(QUICK_SETTINGS)
    }

    @Test
    fun `a tap that could not be carried out in time is dropped`() {
        on(Tap(WIDGETS, 0))
        assertThat(on(Looked(free), 6_000)).isEmpty()
        assertThat(state.problem).isEqualTo(Problem.NO_ANSWER)
    }

    @Test
    fun `a second choice that cannot be shown leaves the one that works`() {
        fun kept(problem: Problem, tapped: ClusterView, look: Look, now: Long = 5_000) {
            state = ClusterState()
            put(WAZE)
            on(Tap(tapped, 2_000))
            assertThat(on(Looked(look.with(there(WAZE))), now)).isEmpty()
            assertThat(state).isEqualTo(ClusterState(WAZE, Phase.ON, WAZE, problem, since = 2_000, seenAt = now))
        }
        kept(Problem.NOT_OPEN, GOOGLE_MAPS, free.copy(windows = centre.take(1)))
        kept(Problem.NO_APP, GOOGLE_MAPS, free.copy(installed = setOf(WAZE)))
        kept(Problem.NO_ANSWER, GOOGLE_MAPS, free, now = 7_100)
        // Another app on the cluster, or a car that cannot be asked, is wrong for both.
        put(WAZE)
        on(Tap(GOOGLE_MAPS, 2_000))
        assertThat(on(Looked(free.with(ClusterWindow("AA", "com.carlosrpg.autosink", 2))), 5_000)).contains(GiveBack)
    }

    @Test
    fun `widgets alone that are gone from the cluster give it back`() {
        put(WIDGETS)
        assertThat(on(Looked(free.with(widgets)), 60_000)).isEmpty()
        assertThat(on(Looked(free), 62_900)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        assertThat(on(Looked(free), 63_100)).contains(GiveBack)
        assertThat(state.problem).isEqualTo(Problem.REFUSED)
    }

    @Test
    fun `widgets that cannot be drawn do not take a map away`() {
        put(WAZE)
        assertThat(on(NotDrawn)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        assertThat(state.problem).isEqualTo(Problem.NO_WIDGETS)
        assertThat(on(ClusterEvent.Redraw)).containsExactly(Draw)
        assertThat(state.problem).isNull()
        state = ClusterState()
        put(WIDGETS)
        assertThat(on(NotDrawn)).contains(GiveBack)
        assertThat(state.problem).isEqualTo(Problem.REFUSED)
    }

    @Test
    fun `only apps that another one put there are rivals`() {
        fun rival(window: ClusterWindow, added: Boolean = false) =
            free.with(window).run { if (added) copy(added = this.added + window.packageName) else this }.rival()
        assertThat(rival(ClusterWindow("com.example/com.example.Main", "com.example", 2), added = true)).isEqualTo("com.example")
        assertThat(rival(ClusterWindow("com.example/com.example.Main", "com.example", 0), added = true)).isNull()
        assertThat(rival(ClusterWindow("com.example/com.example.Main", "com.example", 2, visible = false), added = true)).isNull()
        // What the car itself keeps there is not known, and Maps opens its own window there by itself.
        assertThat(rival(ClusterWindow("com.car/com.car.Panel", "com.car", 2))).isNull()
        assertThat(rival(there(GOOGLE_MAPS))).isNull()
        assertThat(rival(ClusterWindow("CarDeck cluster", "com.carlosrpg.cardeck", 2), added = true)).isNull()
        // A map whose own window was moved there.
        val waze = "com.carlosrpg.waze"
        assertThat(rival(ClusterWindow("$waze/com.waze.MainActivity", waze, 2))).isEqualTo(waze)
    }

    @Test
    fun `everything that goes wrong gives the cluster back`() {
        fun lost(problem: Problem, change: () -> List<ClusterStep>) {
            state = ClusterState()
            put(WAZE)
            assertThat(change()).contains(GiveBack)
            on(GaveBack(sent = true))
            assertThat(state).isEqualTo(ClusterState(problem = problem, by = state.by))
        }
        val shows = free.with(there(WAZE))
        lost(Problem.LOST_DISPLAY) { on(Looked(shows.copy(display = null)), 1_100) }
        lost(Problem.TAKEN) { on(Looked(shows.with(ClusterWindow("AA", "com.carlosrpg.autosink", 2))), 1_100) }
        lost(Problem.CLOSED) {
            assertThat(on(Looked(free), 3_900)).isEmpty()
            on(Looked(free), 4_100)
        }
        lost(Problem.CANNOT_SEE) {
            assertThat(on(Looked(free.copy(windows = null)), 15_000)).isEmpty()
            on(Looked(free.copy(windows = null)), 16_100)
        }
        lost(Problem.REFUSED) { on(Failed(Problem.REFUSED)) }
    }

    @Test
    fun `a map that does not open, or a request that does not go out, gives the cluster back`() {
        on(Tap(WAZE, 0))
        on(Looked(free), 100)
        assertThat(on(Looked(free), 15_000)).isEmpty()
        assertThat(on(Looked(free), 15_200)).contains(GiveBack)
        assertThat(state.problem).isEqualTo(Problem.DID_NOT_OPEN)
        state = ClusterState()
        on(Tap(WIDGETS, 0))
        on(Looked(free), 100)
        assertThat(on(Failed(Problem.NO_ANSWER))).contains(GiveBack)
        // Removing the widgets went wrong too: no circle.
        assertThat(on(Failed(Problem.REFUSED))).isEmpty()
    }

    @Test
    fun `the other map that opens over the chosen one is covered again, once`() {
        put(WAZE)
        val both = free.with(there(WAZE), there(GOOGLE_MAPS))
        assertThat(on(Looked(both), 2_000)).containsExactly(Start(WAZE))
        assertThat(on(Looked(both), 3_000)).isEmpty()
    }

    @Test
    fun `after a kill what is still there is kept, without a request to the car, and what is not is given back`() {
        assertThat(on(Recovered(WAZE, sameStart = true, kills = 1))).containsExactly(Draw)
        assertThat(on(Looked(free.with(there(WAZE))), 1_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        state = ClusterState()
        on(Recovered(WAZE, sameStart = true, kills = 1))
        assertThat(on(Looked(free), 3_100)).contains(GiveBack)
        state = ClusterState()
        assertThat(on(Recovered(WIDGETS, sameStart = true, kills = 3))).contains(GiveBack)
        assertThat(state.problem).isEqualTo(Problem.INTERRUPTED)
        // The car was only switched off and on.
        state = ClusterState()
        assertThat(on(Recovered(WIDGETS, sameStart = false, kills = 1))).contains(GiveBack)
        assertThat(state.problem).isNull()
    }

    @Test
    fun `without a tap the car is never asked for the cluster`() {
        val starts = listOf(ClusterState()) + ClusterView.entries.flatMap { view -> Phase.entries.map { ClusterState(view, it, view) } }
        val maps = listOf(free.with(there(WAZE)), free.with(there(GOOGLE_MAPS)))
        val looks = maps + free + free.copy(windows = null) + free.copy(display = null)
        val events = looks.map(::Looked) + Failed(Problem.REFUSED) + GaveBack(true) + GaveBack(false) +
            ClusterEvent.Redraw + Retry + NotDrawn + ClusterView.entries.map { Recovered(it, sameStart = true, kills = 1) }
        for (start in starts.filter { it.phase != Phase.CHECKING }) for (event in events) for (now in listOf(1L, 60_000L)) {
            assertThat(start.on(event, now).second).doesNotContain(Ask)
        }
    }

    @Test
    fun `the widgets are over a map only when the user wants them`() {
        assertThat(ClusterState(WAZE, Phase.ON, WAZE).drawsWidgets(overMap = false)).isFalse()
        assertThat(ClusterState(WAZE, Phase.ON, WAZE).drawsWidgets(overMap = true)).isTrue()
        assertThat(ClusterState(WIDGETS, Phase.ON, WIDGETS).drawsWidgets(overMap = false)).isTrue()
        assertThat(ClusterState(WAZE, Phase.CHECKING).drawsWidgets(overMap = true)).isFalse()
    }

    private val report = """
        |WINDOW MANAGER WINDOWS (dumpsys window windows)
        |  Window #0 Window{77aa u10 com.example/com.example.Main}:
        |    mDisplayId=0 rootTaskId=4 mSession=Session{8d3 3012:u10a10088} mClient=android.os.BinderProxy@c7
        |    mOwnerUid=1010088 showForAllUsers=false package=com.example appop=NONE
        |    isOnScreen=false
        |    isVisible=false
        |  Window #1 Window{5b1f0a2 u10 QuickSettings cluster widgets}:
        |    mDisplayId=2 mSession=Session{8d3 3012:u10a10087} mClient=android.os.BinderProxy@c6
        |    mOwnerUid=1010087 showForAllUsers=false package=com.carlosrpg.cherry.quicksettings appop=SYSTEM_ALERT_WINDOW
        |    isOnScreen=true
        |    isVisible=true
        |
        |  Windows waiting to destroy their surface:
        |  Destroy #0 Window{66bb u10 com.gone/com.gone.Main}:
        |    mDisplayId=0 mSession=Session{8d3 3012:u10a10089} mClient=android.os.BinderProxy@c8
        |    mOwnerUid=1010089 showForAllUsers=false package=com.gone appop=NONE
        |    isVisible=false
        |
        |  mGlobalConfiguration={1.0 ?mcc?mnc [en_US] ldltr}
        |  mCurrentFocus=Window{77aa u10 com.example/com.example.Main}
    """.trimMargin()

    @Test
    fun `the windows of every display are read from the system's report, and nothing from its other lists`() {
        assertThat(windowsFrom(report)).containsExactly(
            ClusterWindow("com.example/com.example.Main", "com.example", 0, visible = false),
            ClusterWindow("QuickSettings cluster widgets", QUICK_SETTINGS, 2),
        ).inOrder()
    }

    @Test
    fun `a report that is not whole, or has a window that cannot be read, says nothing`() {
        fun without(text: String) = report.also { assertThat(it).contains(text) }.replace(text, "")
        assertThat(windowsFrom(without("    mOwnerUid=1010087"))).isNull()
        assertThat(windowsFrom(without("    mDisplayId=2"))).isNull()
        assertThat(windowsFrom(without("    isVisible=true"))).isNull()
        assertThat(windowsFrom(without("  mGlobalConfiguration="))).isNull()
        assertThat(windowsFrom(report.substringBefore("  Window #1"))).isNull()
        assertThat(windowsFrom("Permission Denial: can't dump WindowManager")).isNull()
        assertThat(windowsFrom("  mGlobalConfiguration={1.0}")).isNull()
    }

    @Test
    fun `the places are inside the oval, apart from each other and clear of the maps' own parts`() {
        assertThat(CLUSTER_SPOTS).hasSize(CLUSTER_WIDGETS.size)
        fun inside(x: Int, y: Int) = (x - 960) / 768.0 * ((x - 960) / 768.0) + (y - 360) / 360.0 * ((y - 360) / 360.0) <= 1
        for ((i, spot) in CLUSTER_SPOTS.withIndex()) {
            for (x in listOf(spot.left, spot.right)) for (y in listOf(spot.top, spot.bottom)) assertThat(inside(x, y)).isTrue()
            assertThat(spot.right <= 960).isEqualTo(i < CLUSTER_SIDE)
            // The turn card, and the car with its speed and the trip below it.
            assertThat(spot.left < 808 && spot.right > 358 && spot.top < 390 && spot.bottom > 216).isFalse()
            assertThat(spot.left < 1250 && spot.right > 680 && spot.bottom > 420).isFalse()
            for (other in CLUSTER_SPOTS.drop(i + 1)) {
                val across = spot.left < other.right && other.left < spot.right
                assertThat(across && spot.top < other.bottom && other.top < spot.bottom).isFalse()
            }
        }
    }
}
