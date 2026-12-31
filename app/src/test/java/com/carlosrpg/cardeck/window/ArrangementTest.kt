package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class ArrangementTest {
    private val usable = PxRect(0, 0, 1440, 1920)
    private val top = PxRect(188, 89, 1418, 759)
    private val bottom = PxRect(188, 778, 1418, 1449)
    private val both = mapOf("map" to top, "video" to bottom)

    /** What an app does when it is asked to come to a place. */
    private enum class App { OBEYS, SECOND_TRY, STUCK, FULL_SCREEN, NEVER_SEEN }

    /** A window manager with one window for each app; [windows] is topmost first, and a full-screen one hides what is under it. */
    private inner class Phone(private val kinds: Map<String, App> = emptyMap(), vararg open: Pair<String, PxRect>) {
        val windows = open.toMutableList()
        val moves = mutableListOf<Move>()

        fun seen(): List<AppWindow> {
            val covered = windows.indexOfFirst { it.second == usable }
            return (if (covered < 0) windows else windows.take(covered + 1)).filter { it.first != "backdrop" }.map { AppWindow(it.first, it.second) }
        }

        fun arrange(targets: Map<String, PxRect>): Arrangement {
            val plan = Arrangement(targets, usable)
            while (true) {
                val move = plan.next(seen()) ?: return plan
                moves += move
                assertWithMessage("$moves").that(moves.size).isLessThan(30)
                perform(move, targets, plan)
            }
        }

        private fun perform(move: Move, targets: Map<String, PxRect>, plan: Arrangement) {
            val app = (move as? Move.Open)?.app ?: "backdrop"
            val old = windows.firstOrNull { it.first == app }?.second
            val target = if (app == "backdrop") usable else plan.boundsOf(app) ?: targets.getValue(app)
            windows.removeAll { it.first == app }
            val at = when (kinds[app] ?: App.OBEYS) {
                App.OBEYS -> target
                App.SECOND_TRY -> if ((move as Move.Open).again) target else old ?: PxRect(0, 0, 600, 600)
                App.STUCK -> old ?: PxRect(0, 0, 600, 600)
                App.FULL_SCREEN -> usable
                App.NEVER_SEEN -> return
            }
            windows.add(0, app to at)
        }

        /** The rule of the project: no app over another app's cell, and nothing on screen that the plan does not know. */
        fun check(plan: Arrangement, targets: Map<String, PxRect>) {
            for (w in seen()) {
                assertWithMessage("$w after $moves").that(plan.boundsOf(w.packageName!!)?.near(w.bounds)).isTrue()
                targets.filterKeys { it != w.packageName }.forEach { (other, cell) ->
                    assertWithMessage("${w.packageName} over $other after $moves").that(w.bounds.overlaps(cell)).isFalse()
                }
            }
        }
    }

    @Test
    fun `apps that are not open come one after the other`() {
        val phone = Phone()
        val plan = phone.arrange(both)
        assertThat(phone.moves).containsExactly(Move.Open("map"), Move.Open("video")).inOrder()
        assertThat(both.keys.map(plan::outcome)).containsExactly(Outcome.PLACED, Outcome.PLACED)
        phone.check(plan, both)
    }

    @Test
    fun `nothing is done when all is in place`() {
        val phone = Phone(emptyMap(), "map" to top, "video" to bottom)
        phone.arrange(both)
        assertThat(phone.moves).isEmpty()
    }

    @Test
    fun `two apps change places`() {
        val phone = Phone(emptyMap(), "map" to bottom, "video" to top)
        val plan = phone.arrange(both)
        assertThat(phone.moves).containsExactly(Move.Open("map"), Move.Open("video")).inOrder()
        phone.check(plan, both)
    }

    @Test
    fun `another app is covered first, then the layout comes over the backdrop`() {
        val phone = Phone(emptyMap(), "files" to PxRect(188, 89, 1418, 1449), "map" to top, "video" to bottom)
        val plan = phone.arrange(both)
        assertThat(phone.moves.first()).isEqualTo(Move.Backdrop)
        assertThat(both.keys.map(plan::outcome)).containsExactly(Outcome.PLACED, Outcome.PLACED)
        phone.check(plan, both)
    }

    @Test
    fun `an app that ignores the first way is asked the other way`() {
        val phone = Phone(mapOf("map" to App.SECOND_TRY), "map" to PxRect(0, 0, 600, 600))
        val plan = phone.arrange(both)
        assertThat(phone.moves.take(2)).containsExactly(Move.Open("map"), Move.Open("map", again = true)).inOrder()
        assertThat(plan.outcome("map")).isEqualTo(Outcome.PLACED)
        phone.check(plan, both)
    }

    @Test
    fun `an app stuck over another cell is taken off the screen`() {
        val phone = Phone(mapOf("map" to App.STUCK), "map" to bottom)
        val plan = phone.arrange(both)
        assertThat(plan.outcome("map")).isEqualTo(Outcome.REMOVED)
        assertThat(plan.boundsOf("map")).isNull()
        assertThat(plan.outcome("video")).isEqualTo(Outcome.PLACED)
        phone.check(plan, both)
    }

    @Test
    fun `an app stuck where it covers nobody stays there`() {
        val at = PxRect(188, 89, 1000, 700)
        val phone = Phone(mapOf("map" to App.STUCK), "map" to at)
        val plan = phone.arrange(both)
        assertThat(plan.outcome("map")).isEqualTo(Outcome.ELSEWHERE)
        assertThat(plan.boundsOf("map")).isEqualTo(at)
        phone.check(plan, both)
    }

    @Test
    fun `an app that only opens full screen is not kept, alone or with another`() {
        for (targets in listOf(both, mapOf("map" to top))) {
            val phone = Phone(mapOf("map" to App.FULL_SCREEN))
            val plan = phone.arrange(targets)
            assertThat(plan.outcome("map")).isEqualTo(Outcome.REMOVED)
            phone.check(plan, targets)
        }
    }

    @Test
    fun `an app that never shows is given up, and the other is placed`() {
        val phone = Phone(mapOf("map" to App.NEVER_SEEN))
        val plan = phone.arrange(both)
        assertThat(plan.outcome("map")).isEqualTo(Outcome.TIMED_OUT)
        assertThat(plan.outcome("video")).isEqualTo(Outcome.PLACED)
        phone.check(plan, both)
    }

    @Test
    fun `an app the system refuses is not tried again`() {
        val plan = Arrangement(both, usable)
        assertThat(plan.next(emptyList())).isEqualTo(Move.Open("map"))
        plan.refused("map")
        assertThat(plan.next(emptyList())).isEqualTo(Move.Open("video"))
        assertThat(plan.next(listOf(AppWindow("video", bottom)))).isNull()
        assertThat(plan.outcome("map")).isEqualTo(Outcome.REFUSED)
    }

    @Test
    fun `whatever the apps do, it ends and none covers another cell`() {
        val places = listOf(null, top, bottom, usable, PxRect(188, 89, 1418, 1449), PxRect(0, 0, 600, 600))
        for (a in App.entries) for (b in App.entries) for (pa in places) for (pb in places) {
            val open = listOfNotNull(pa?.let { "map" to it }, pb?.let { "video" to it }).toTypedArray()
            val phone = Phone(mapOf("map" to a, "video" to b), *open)
            phone.check(phone.arrange(both), both)
        }
    }

    @Test
    fun `another package inside the place of an app that was asked to come is taken for it`() {
        val asked = mapOf("map" to top)
        val dialog = PxRect(300, 200, 900, 600)
        fun owner(name: String?, at: PxRect, before: Set<String> = emptySet()) =
            attributed(listOf(AppWindow(name, at)), asked, before).single().packageName
        assertThat(owner("login", top)).isEqualTo("map")
        assertThat(owner("login", dialog)).isEqualTo("map")
        assertThat(owner(null, top)).isEqualTo("map")
        assertThat(owner("login", usable)).isEqualTo("login")
        assertThat(owner("login", bottom)).isEqualTo("login")
        assertThat(owner("files", top, before = setOf("files"))).isEqualTo("files")
    }

    @Test
    fun `a move that could not be asked for is not called refused`() {
        assertThat(Moved(bottom, "no task id").verdict(top)).isEqualTo("NOT TRIED: no task id")
        assertThat(Moved(top, null).verdict(top)).isEqualTo("MOVES")
        assertThat(Moved(bottom, null).verdict(top)).isEqualTo("REFUSED")
        assertThat(Moved(null, null).verdict(top)).isEqualTo("REFUSED")
    }

    @Test
    fun `an app that was given up and comes to its place after all is one of the deck's`() {
        val reports = listOf(
            AppReport("map", top, Outcome.PLACED, top, emptyList()),
            AppReport("video/.Main", bottom, Outcome.TIMED_OUT, null, emptyList()),
        )
        val map = AppWindow("map", top)
        assertThat(reports.withLate(listOf(map), emptySet())).isNull()
        assertThat(reports.withLate(listOf(map, AppWindow("video", usable)), emptySet())).isNull()
        assertThat(reports.withLate(listOf(map, AppWindow("other", bottom)), setOf("other"))).isNull()
        val come = reports.withLate(listOf(map, AppWindow("video", bottom)), emptySet())!!
        assertThat(come[1].outcome).isEqualTo(Outcome.PLACED)
        assertThat(come.waited()).isEmpty()
        // Not before it is known whose window it is.
        assertThat(reports.withLate(listOf(map, AppWindow(null, bottom)), emptySet())).isNull()
        assertThat(come.withLate(listOf(map, AppWindow("video", bottom)), emptySet())).isNull()
    }
}
