package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect

/** One step of the recipe in docs/ARCHITECTURE.md, "App windows". */
sealed interface Move {
    /** The backdrop in front of every app. */
    data object Backdrop : Move

    /** The app brought to its target; [again]: the first way had no effect, so the other one. */
    data class Open(val app: String, val again: Boolean = false) : Move
}

enum class Outcome {
    PLACED,

    /** On screen, in another place, covering no other app's cell. */
    ELSEWHERE,

    /** It would have covered another app's cell, so it was taken off the screen. */
    REMOVED,
    NOT_INSTALLED, REFUSED, TIMED_OUT,

    /** Its only task is on another display, the instrument cluster: opening it here would take it from there. */
    ON_CLUSTER,
}

/**
 * Whose windows [apps] are, for the apps [asked] to come and their places. A screen of another package that came up inside such a place
 * is taken for the app's own (a sign-in, a permission prompt), and so is one whose owner is not known yet; not one of [before],
 * which was on screen before the first step.
 */
fun attributed(apps: List<AppWindow>, asked: Map<String, PxRect>, before: Set<String>) = apps.map { w ->
    if (w.packageName in asked || w.packageName in before) return@map w
    val owner = asked.entries.firstOrNull { it.value.holds(w.bounds) }?.key
    if (owner == null) w else w.copy(packageName = owner)
}

/** The apps that were given up for taking too long, and their places, where one may still come up. */
fun List<AppReport>.waited() = filter { it.outcome == Outcome.TIMED_OUT }.associate { it.app.substringBefore('/') to it.target }

/**
 * The reports with those of [waited] that are among [apps] now in their places; null: none is. [others]: as in [attributed]. A window whose
 * owner is not known yet may be another app's: the next look tells.
 */
fun List<AppReport>.withLate(apps: List<AppWindow>, others: Set<String>): List<AppReport>? {
    val waited = waited()
    val known = apps.filter { it.packageName != null }
    val come = attributed(known, waited, others).filter { w -> waited[w.packageName]?.near(w.bounds) == true }.map { it.packageName }
    if (come.isEmpty()) return null
    return map {
        val late = it.outcome == Outcome.TIMED_OUT && it.app.substringBefore('/') in come
        if (late) it.copy(outcome = Outcome.PLACED, bounds = it.target) else it
    }
}

/**
 * Chooses the next step from what is on screen. [targets]: package to pixels, in the order to open them; they do not overlap.
 * Pure: the engine performs each step, waits, and asks again with what it sees then.
 */
class Arrangement(private val targets: Map<String, PxRect>, private val usable: PxRect) {
    private enum class Phase {
        NEW, OPENED, REOPENED,

        /** Seen at [settled], for good. */
        SETTLED, REMOVED, REFUSED, LOST,
    }

    private val phase = targets.mapValuesTo(LinkedHashMap()) { Phase.NEW }
    private val settled = mutableMapOf<String, PxRect>()
    private val raises = mutableMapOf<String, Int>()
    private var last: Move? = null
    private var backdrops = 0

    /** Null: nothing more to do. */
    fun next(seen: List<AppWindow>): Move? {
        targets.keys.forEach { learn(it, seen) }
        return choose(seen).also { last = it }
    }

    /** The system threw an error for the last step on [app]. */
    fun refused(app: String) {
        phase[app] = Phase.REFUSED
    }

    fun outcome(app: String) = when (phase[app]) {
        Phase.SETTLED -> if (settled.getValue(app).near(targets.getValue(app))) Outcome.PLACED else Outcome.ELSEWHERE
        Phase.REMOVED -> Outcome.REMOVED
        Phase.REFUSED -> Outcome.REFUSED
        else -> Outcome.TIMED_OUT
    }

    /** Where the app's window is, for the apps that stay on screen. */
    fun boundsOf(app: String) = settled[app]?.takeIf { phase[app] == Phase.SETTLED }

    private fun learn(app: String, seen: List<AppWindow>) {
        val windows = seen.filter { it.packageName == app }.map { it.bounds }
        if (windows.isEmpty() || phase[app] == Phase.REFUSED || phase[app] == Phase.REMOVED) return
        val target = targets.getValue(app)
        if (windows.any(target::near)) {
            phase[app] = Phase.SETTLED
            settled[app] = target
            return
        }
        val now = windows.maxBy { it.width.toLong() * it.height }
        when (phase[app]) {
            Phase.SETTLED -> if (!now.near(settled.getValue(app))) phase[app] = giveUp(app, now)
            Phase.REOPENED, Phase.LOST -> phase[app] = giveUp(app, now)
            else -> Unit
        }
    }

    private fun giveUp(app: String, at: PxRect): Phase {
        val blocks = targets.any { (other, cell) -> other != app && cell.overlaps(at) }
        if (blocks || at.holds(usable)) return Phase.REMOVED
        settled[app] = at
        return Phase.SETTLED
    }

    private fun choose(seen: List<AppWindow>): Move? {
        if (seen.any { !belongs(it) } && last != Move.Backdrop && backdrops < 2 + targets.size) {
            backdrops++
            return Move.Backdrop
        }
        for (app in targets.keys) {
            when (phase[app]) {
                Phase.NEW -> {
                    phase[app] = Phase.OPENED
                    return Move.Open(app)
                }
                // Not seen either: it may be under one of our panes, at its old place.
                Phase.OPENED -> {
                    phase[app] = Phase.REOPENED
                    return Move.Open(app, again = true)
                }
                Phase.REOPENED -> phase[app] = Phase.LOST
                // In place before, and hidden since by a step for another app.
                Phase.SETTLED -> if (seen.none { it.packageName == app && settled.getValue(app).near(it.bounds) }) {
                    val n = (raises[app] ?: 0) + 1
                    raises[app] = n
                    if (n <= targets.size + 1) return Move.Open(app)
                    phase[app] = Phase.LOST
                }
                else -> Unit
            }
        }
        return null
    }

    /** False: this window has to leave the screen. */
    private fun belongs(w: AppWindow): Boolean {
        val app = w.packageName ?: return true
        return when (phase[app]) {
            Phase.NEW, Phase.OPENED, Phase.REOPENED -> true
            // A second window elsewhere is a dialog's or a duplicate task's.
            Phase.SETTLED -> settled.getValue(app).holds(w.bounds)
            else -> false
        }
    }
}
