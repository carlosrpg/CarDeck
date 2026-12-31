package com.carlosrpg.cardeck.cluster

import com.carlosrpg.cardeck.cluster.ClusterEvent.Failed
import com.carlosrpg.cardeck.cluster.ClusterEvent.GaveBack
import com.carlosrpg.cardeck.cluster.ClusterEvent.Leave
import com.carlosrpg.cardeck.cluster.ClusterEvent.Looked
import com.carlosrpg.cardeck.cluster.ClusterEvent.NotDrawn
import com.carlosrpg.cardeck.cluster.ClusterEvent.Recovered
import com.carlosrpg.cardeck.cluster.ClusterEvent.Retry
import com.carlosrpg.cardeck.cluster.ClusterEvent.Tap
import com.carlosrpg.cardeck.cluster.ClusterStep.Ask
import com.carlosrpg.cardeck.cluster.ClusterStep.AskAgain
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
    private val free = Look(2, true, centre, CLUSTER_APPS.keys, centre.map { it.packageName }.toSet() + "com.example" + "com.other")
    private val widgets = ClusterWindow("CarDeck cluster", "com.carlosrpg.cardeck", 2)
    /** An ordinary app on the cluster, and one that only draws over it. */
    private val app = ClusterWindow("com.example/com.example.Main", "com.example", 2)
    private val second = ClusterWindow("com.other/com.other.Main", "com.other", 2)
    private val drawing = ClusterWindow("Their widgets", "com.example", 2, overlay = true)
    private fun there(view: ClusterView) = CLUSTER_APPS.getValue(view).let { ClusterWindow(it.window, it.packageName, 2) }

    /** The first is on top. */
    private fun Look.with(vararg more: ClusterWindow) = copy(windows = more.toList() + windows!!)

    private fun on(event: ClusterEvent, now: Long = 0) = state.on(event, now).let { (next, steps) ->
        state = next
        steps
    }

    private fun put(view: ClusterView) {
        on(Tap(view, 0))
        on(Looked(free), 100)
        on(Looked(free.with(if (view == WIDGETS) widgets else there(view))), 1_000)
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
    fun `going from one source to another does not ask for the view again, because a second request ends it`() {
        put(WAZE)
        on(Tap(GOOGLE_MAPS, 2_000))
        assertThat(on(Looked(free.with(there(WAZE))), 2_100)).containsExactly(Remember, Draw, Start(GOOGLE_MAPS), CloseWaze).inOrder()
        // It is on its way: a second tap is not another wish.
        assertThat(on(Tap(GOOGLE_MAPS, 2_200))).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.OPENING)
        on(Tap(WIDGETS, 3_000))
        assertThat(on(Looked(free), 3_100)).containsExactly(Remember, Draw).inOrder()
    }

    @Test
    fun `what is there can be sent again by hand, as the driver or the car may have changed the view`() {
        put(WAZE)
        assertThat(on(Tap(WAZE, 2_000))).isEmpty()
        assertThat(on(Looked(free.with(there(WAZE))), 2_100)).containsExactly(Remember, Draw, AskAgain, Start(WAZE)).inOrder()
    }

    @Test
    fun `a tap is carried out also when another app is there, through the car's own panel because its view may be up`() {
        for (other in listOf(app, drawing, there(GOOGLE_MAPS), there(WAZE))) {
            state = ClusterState()
            on(Tap(WAZE, 0))
            assertThat(on(Looked(free.with(other)), 100)).containsExactly(Remember, Draw, AskAgain, Start(WAZE)).inOrder()
        }
        // On top of the app that was there, which stays under it.
        state = ClusterState()
        on(Tap(WAZE, 0))
        on(Looked(free.with(app)), 100)
        assertThat(on(Looked(free.with(app)), 1_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.OPENING)
        on(Looked(free.with(there(WAZE), app)), 2_000)
        assertThat(state.phase).isEqualTo(Phase.ON)
        assertThat(on(Looked(free.with(there(WAZE), app)), 4_000)).isEmpty()
    }

    @Test
    fun `what opens under the app that was there is not called shown`() {
        on(Tap(WAZE, 0))
        on(Looked(free.with(app)), 100)
        assertThat(on(Looked(free.with(app, there(WAZE))), 15_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.OPENING)
        assertThat(on(Looked(free.with(app, there(WAZE))), 15_200)).containsExactly(Draw, Forget)
        val left = ClusterState(phase = Phase.YIELDED, problem = Problem.COVERED, by = "com.example", seenAt = 15_200, maybeUp = true)
        assertThat(state).isEqualTo(left)
    }

    @Test
    fun `another app that comes gets the cluster, and the car is asked nothing`() {
        fun yields(view: ClusterView, vararg windows: ClusterWindow) {
            assertThat(on(Looked(free.with(*windows)), 2_000)).containsExactly(Draw, Forget)
            assertThat(state.problem).isEqualTo(Problem.TAKEN)
            assertThat(state.shown).isEqualTo(CAR)
            assertThat(state.drawsWidgets(overMap = true)).isFalse()
            // Nor does it come back by itself.
            assertThat(on(Looked(free.with(*windows)), 60_000)).isEmpty()
            assertThat(on(Leave(free))).doesNotContain(GiveBack)
            // Only by hand, and the view may still be up when nobody is there.
            val before = state
            on(Tap(view, 70_000))
            assertThat(on(Looked(free), 70_100)).contains(AskAgain)
            state = before
            on(Tap(view, 70_000))
            assertThat(on(Looked(free.with(*windows)), 70_100)).contains(AskAgain)
        }
        for (view in listOf(WAZE, WIDGETS)) {
            val ours = if (view == WAZE) there(WAZE) else widgets
            for (other in listOf(app, drawing, there(GOOGLE_MAPS))) {
                state = ClusterState()
                put(view)
                if (view == WAZE) yields(view, other, ours) else yields(view, ours, other)
            }
        }
        // While it was still opening.
        state = ClusterState()
        on(Tap(WAZE, 0))
        on(Looked(free), 100)
        yields(WAZE, app)
        assertThat(state.since).isEqualTo(70_000)
    }

    @Test
    fun `an app that was there and comes to the front again has taken the cluster`() {
        on(Tap(WAZE, 0))
        on(Looked(free.with(app)), 100)
        on(Looked(free.with(there(WAZE), app)), 1_000)
        assertThat(on(Looked(free.with(app, there(WAZE))), 2_000)).containsExactly(Draw, Forget)
        assertThat(state.by).isEqualTo("com.example")
        // The deck's widgets are over every app: the order of those under them tells.
        state = ClusterState()
        on(Tap(WIDGETS, 0))
        on(Looked(free.with(app, second)), 100)
        assertThat(on(Looked(free.with(widgets, app, second)), 1_000)).isEmpty()
        assertThat(on(Looked(free.with(widgets, second, app)), 2_000)).containsExactly(Draw, Forget)
        assertThat(state.by).isEqualTo("com.other")
        // Not when the first has only closed.
        state = ClusterState()
        on(Tap(WIDGETS, 0))
        on(Looked(free.with(app, second)), 100)
        assertThat(on(Looked(free.with(widgets, second)), 1_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        // One that left and comes again.
        on(Looked(free.with(widgets)), 2_000)
        assertThat(on(Looked(free.with(widgets, second)), 3_000)).containsExactly(Draw, Forget)
    }

    @Test
    fun `the car's own panel can be chosen in every phase, and also when another app has the cluster`() {
        val all = listOf(GiveBack, CloseWaze)
        assertThat(on(Tap(CAR, 0))).containsAtLeastElementsIn(all)
        for (phase in Phase.entries) {
            state = ClusterState(WAZE, phase, WAZE)
            on(Looked(free.with(app)))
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
        assertThat(on(Retry(free), 2_000)).containsExactly(GiveBack)
        // A map now would open behind the car's panel: the request that is due comes first.
        assertThat(on(Tap(WAZE, 2_500), 2_500)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.LEAVING)
        assertThat(on(GaveBack(sent = true))).containsExactly(Forget)
        assertThat(state.phase).isEqualTo(Phase.CAR)
        on(Tap(WAZE, 3_000), 3_000)
        assertThat(on(Looked(free), 3_100)).contains(Ask)
        // Another app has come before the request could go out: the cluster is its own.
        state = ClusterState()
        put(WIDGETS)
        on(Tap(CAR, 2_000))
        on(GaveBack(sent = false))
        assertThat(on(Retry(free.with(app)), 4_000)).containsExactly(Draw, Forget)
        assertThat(state.problem).isEqualTo(Problem.TAKEN)
    }

    @Test
    fun `leaving the deck gives the cluster back only if the deck has it`() {
        assertThat(on(Leave(free))).isEmpty()
        put(WAZE)
        assertThat(on(Leave(free))).contains(GiveBack)
        state = ClusterState()
        put(WAZE)
        // It came after the last look.
        assertThat(on(Leave(free.with(app, there(WAZE))))).containsExactly(Draw, Forget)
        assertThat(on(Leave(free))).isEmpty()
        // A tap that was not carried out yet is dropped.
        on(Tap(WAZE, 3_000))
        assertThat(on(Leave(free))).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.YIELDED)
        state = ClusterState()
        on(Tap(WAZE, 0))
        assertThat(on(Leave(free))).isEmpty()
        assertThat(state).isEqualTo(ClusterState())
    }

    @Test
    fun `an app that shows again when the deck's own is gone keeps the cluster`() {
        on(Tap(WAZE, 0))
        on(Looked(free.with(app)), 100)
        on(Looked(free.with(there(WAZE), app.copy(visible = false))), 1_000)
        assertThat(state.phase).isEqualTo(Phase.ON)
        assertThat(on(Looked(free.with(app)), 3_000)).isEmpty()
        assertThat(on(Looked(free.with(app)), 4_100)).containsExactly(Draw, Forget)
        assertThat(state.by).isEqualTo("com.example")
        // The same when the map never opened, and when the widgets are gone.
        for ((view, late) in listOf(WAZE to 15_200L, WIDGETS to 3_200L)) {
            state = ClusterState()
            on(Tap(view, 0))
            on(Looked(free.with(app)), 100)
            assertThat(on(Looked(free.with(app)), late)).containsExactly(Draw, Forget)
        }
        // Widgets that are always there do not use the view.
        state = ClusterState()
        on(Tap(WAZE, 0))
        on(Looked(free.with(drawing)), 100)
        on(Looked(free.with(drawing, there(WAZE))), 1_000)
        assertThat(on(Looked(free.with(drawing)), 4_100)).contains(GiveBack)
    }

    /** Google Maps opened its own window over the deck's Waze, at 2 s. */
    private fun yielded() {
        state = ClusterState()
        put(WAZE)
        on(Looked(free.with(there(GOOGLE_MAPS), there(WAZE))), 2_000)
        assertThat(state.phase).isEqualTo(Phase.YIELDED)
    }

    @Test
    fun `the view that the deck asked for is given back once when the app that took the cluster has gone`() {
        yielded()
        assertThat(on(Looked(free.with(there(GOOGLE_MAPS))), 50_000)).isEmpty()
        assertThat(on(Looked(free), 52_000)).isEmpty()
        assertThat(on(Looked(free), 54_000)).containsExactly(GiveBack)
        on(GaveBack(sent = true))
        assertThat(state).isEqualTo(ClusterState())
        // It is not tried again: the page has the button.
        yielded()
        assertThat(on(Looked(free), 5_100)).containsExactly(GiveBack)
        assertThat(on(GaveBack(sent = false))).containsExactly(Forget)
        assertThat(state).isEqualTo(ClusterState(problem = Problem.NO_ANSWER, maybeUp = true))
        assertThat(on(Looked(free), 60_000)).isEmpty()
        // A tap that is refused meanwhile does not end the watch.
        yielded()
        on(Tap(WAZE, 3_000))
        on(Looked(free.copy(windows = listOf(there(GOOGLE_MAPS)))), 6_000)
        assertThat(state.problem).isEqualTo(Problem.NOT_OPEN)
        assertThat(on(Looked(free), 8_000)).isEmpty()
        assertThat(on(Looked(free), 9_100)).containsExactly(GiveBack)
    }

    @Test
    fun `after stepping aside nothing is sent while another app may use the cluster`() {
        // QuickSettings shows its widgets there without a map while they are being placed. The deck's own Waze may show again too.
        val used = listOf(app, drawing, there(WAZE)).map { free.with(it) }
        for (left in used + free.copy(windows = null) + free.copy(display = null)) {
            yielded()
            for (now in 3_000L..60_000L step 2_000) assertThat(on(Looked(left), now)).isEmpty()
            assertThat(on(Leave(left), 60_000)).isEmpty()
            // Only from here on is it known that nobody is there.
            assertThat(on(Looked(free), 61_000)).isEmpty()
            // Another one came.
            assertThat(on(Looked(free.with(second)), 63_000)).isEmpty()
            assertThat(on(Looked(free), 65_000)).isEmpty()
            assertThat(on(Looked(free), 67_000)).containsExactly(GiveBack)
        }
    }

    @Test
    fun `another window of an app that was there is not another app`() {
        on(Tap(WIDGETS, 0))
        on(Looked(free.with(app)), 100)
        val popup = ClusterWindow("PopupWindow:1a2b", "com.example", 2)
        assertThat(on(Looked(free.with(widgets, popup, app)), 1_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
    }

    @Test
    fun `after a kill an app that was there before is not one that came`() {
        val known = listOf("com.example")
        for (view in listOf(WAZE, WIDGETS)) {
            val left = if (view == WAZE) free.with(there(WAZE), drawing) else free.with(app)
            state = ClusterState()
            on(Recovered(view, sameStart = true, kills = 1, known))
            assertThat(on(Looked(left), 1_000)).containsExactly(Draw)
            assertThat(state.phase).isEqualTo(Phase.ON)
            assertThat(state.known).isEqualTo(known)
            state = ClusterState()
            on(Recovered(view, sameStart = true, kills = 1, known))
            assertThat(on(Looked(left.with(second)), 1_000)).containsExactly(Draw, Forget)
        }
        // The deck's map has gone and that app shows: it keeps the cluster, also when the deck gives up.
        for (kills in listOf(1, 3)) {
            state = ClusterState()
            on(Recovered(WAZE, sameStart = true, kills, known))
            assertThat(on(Looked(free.with(app)), 3_100)).containsExactly(Draw, Forget)
        }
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
            assertThat(listOf(state.view, state.shown, state.phase, state.problem)).containsExactly(WAZE, WAZE, Phase.ON, problem).inOrder()
        }
        kept(Problem.NOT_OPEN, GOOGLE_MAPS, free.copy(windows = centre.take(1)))
        kept(Problem.NO_APP, GOOGLE_MAPS, free.copy(installed = setOf(WAZE)))
        kept(Problem.NO_ANSWER, GOOGLE_MAPS, free, now = 7_100)
        kept(Problem.NO_ANSWER, GOOGLE_MAPS, free.copy(connected = false))
        // Nothing can be there without the display.
        put(WAZE)
        on(Tap(GOOGLE_MAPS, 2_000))
        assertThat(on(Looked(free.copy(display = null)), 5_000)).contains(GiveBack)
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
    fun `windows that cannot be read are not an empty cluster`() {
        // A tap: nothing is asked, because the deck could not tell what came of it nor who comes after.
        val blind = free.copy(windows = null)
        on(Tap(WAZE, 0))
        assertThat(on(Looked(blind), 3_000)).isEmpty()
        assertThat(state.problem).isEqualTo(Problem.CANNOT_SEE)
        // What is there stays, as it may be another's by now, and the page does not say that it is seen.
        put(WAZE)
        assertThat(on(Looked(blind), 60_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        assertThat(state.problem).isEqualTo(Problem.CANNOT_SEE)
        assertThat(on(Looked(free.with(there(WAZE))), 61_000)).isEmpty()
        assertThat(state.problem).isNull()
        on(Tap(GOOGLE_MAPS, 62_000))
        assertThat(on(Looked(blind), 65_000)).isEmpty()
        assertThat(state.shown).isEqualTo(WAZE)
        // What was never seen to open is the deck's own failure.
        state = ClusterState()
        on(Tap(WAZE, 0))
        on(Looked(free), 100)
        assertThat(on(Looked(blind), 15_200)).contains(GiveBack)
        assertThat(state.problem).isEqualTo(Problem.UNCHECKED)
    }

    @Test
    fun `the car's own windows and what is hidden or on another display are not another app`() {
        put(WAZE)
        val bar = ClusterWindow("Bar", "com.car", 2)
        val none = listOf(bar, app.copy(visible = false), app.copy(display = 0), widgets)
        assertThat(on(Looked(free.with(*none.toTypedArray(), there(WAZE))), 2_000)).isEmpty()
        assertThat(state.phase).isEqualTo(Phase.ON)
        // An app of the car, as a phone projection, is one like any other.
        val projection = ClusterWindow("com.car.phone/com.car.phone.Main", "com.car.phone", 2)
        on(Looked(free.with(projection, there(WAZE))), 3_000)
        assertThat(state.by).isEqualTo("com.car.phone")
    }

    @Test
    fun `everything that goes wrong gives the cluster back`() {
        fun lost(problem: Problem, change: () -> List<ClusterStep>) {
            state = ClusterState()
            put(WAZE)
            assertThat(change()).contains(GiveBack)
            on(GaveBack(sent = true))
            assertThat(state).isEqualTo(ClusterState(problem = problem))
        }
        val shows = free.with(there(WAZE))
        lost(Problem.LOST_DISPLAY) { on(Looked(shows.copy(display = null)), 1_100) }
        lost(Problem.CLOSED) {
            assertThat(on(Looked(free), 3_900)).isEmpty()
            on(Looked(free), 4_100)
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
    fun `after a kill what is still there is kept, without a request to the car, and what is not is given back`() {
        // The widgets went with the process. They are drawn only after a look.
        assertThat(on(Recovered(WAZE, sameStart = true, kills = 1))).isEmpty()
        assertThat(state.drawsWidgets(overMap = true)).isFalse()
        assertThat(on(Looked(free.with(there(WAZE))), 1_000)).containsExactly(Draw)
        assertThat(state.phase).isEqualTo(Phase.ON)
        state = ClusterState()
        on(Recovered(WIDGETS, sameStart = true, kills = 1))
        assertThat(on(Looked(free), 1_000)).containsExactly(Draw)
        on(Looked(free.with(widgets)), 2_000)
        assertThat(state.phase).isEqualTo(Phase.ON)
        state = ClusterState()
        on(Recovered(WAZE, sameStart = true, kills = 1))
        assertThat(on(Looked(free), 2_900)).isEmpty()
        assertThat(on(Looked(free), 3_100)).contains(GiveBack)
        state = ClusterState()
        on(Recovered(WIDGETS, sameStart = true, kills = 3))
        assertThat(on(Looked(free), 100)).contains(GiveBack)
        assertThat(state.problem).isEqualTo(Problem.INTERRUPTED)
        // The car was only switched off and on.
        state = ClusterState()
        on(Recovered(WIDGETS, sameStart = false, kills = 1))
        assertThat(on(Looked(free), 100)).contains(GiveBack)
        assertThat(state.problem).isNull()
    }

    @Test
    fun `after a kill the cluster is not taken from an app that came meanwhile, nor from one that cannot be seen`() {
        for (same in listOf(true, false)) for (view in listOf(WAZE, WIDGETS)) for (kills in listOf(1, 3)) {
            state = ClusterState()
            on(Recovered(view, same, kills))
            val left = if (view == WAZE) free.with(there(WAZE)) else free
            assertThat(on(Looked(left.with(app)), 1_000)).containsExactly(Draw, Forget)
            val yielded = ClusterState(phase = Phase.YIELDED, problem = Problem.TAKEN, by = "com.example", seenAt = 1_000, maybeUp = true)
            assertThat(state).isEqualTo(yielded)
            state = ClusterState()
            on(Recovered(view, same, kills))
            assertThat(on(Looked(free.copy(windows = null)), 14_000)).isEmpty()
            assertThat(on(Looked(free.copy(windows = null)), 15_100)).containsExactly(Draw, Forget)
            assertThat(state.problem).isEqualTo(Problem.CANNOT_SEE)
        }
        // A tap meanwhile cannot trust the view.
        state = ClusterState()
        on(Recovered(WAZE, sameStart = false, kills = 1))
        on(Tap(WIDGETS, 100))
        assertThat(on(Looked(free), 200)).contains(AskAgain)
    }

    @Test
    fun `without a tap the car is never asked for the cluster`() {
        val starts = listOf(ClusterState()) + ClusterView.entries.flatMap { view -> Phase.entries.map { ClusterState(view, it, view) } }
        val maps = listOf(free.with(there(WAZE)), free.with(there(GOOGLE_MAPS)))
        val looks = maps + free + free.copy(windows = null) + free.copy(display = null)
        val events = looks.map(::Looked) + Failed(Problem.REFUSED) + GaveBack(true) + GaveBack(false) +
            ClusterEvent.Redraw + Retry(free) + Leave(free) +
            NotDrawn + ClusterView.entries.map { Recovered(it, sameStart = true, kills = 1) }
        for (start in starts.filter { it.phase != Phase.CHECKING }) for (event in events) for (now in listOf(1L, 60_000L)) {
            assertThat(start.on(event, now).second).containsNoneOf(Ask, AskAgain)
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
        |    mAttrs={(0,0)(fillxfill) sim={adjust=pan} ty=APPLICATION_OVERLAY fmt=TRANSLUCENT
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
            ClusterWindow("QuickSettings cluster widgets", "com.carlosrpg.cherry.quicksettings", 2, overlay = true),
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
