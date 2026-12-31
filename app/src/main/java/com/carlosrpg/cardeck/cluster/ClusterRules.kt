package com.carlosrpg.cardeck.cluster

import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.window.PROJECTIONS

/** [CAR]: the car's own panel. [CHECKING]: tapped, and nothing sent yet. [LEAVING]: the car has not taken its panel back yet. */
enum class Phase { CAR, CHECKING, OPENING, ON, LEAVING }

/** Why the cluster has the car's own panel and not what was asked. */
enum class Problem {
    NO_APP, NO_DISPLAY, CANNOT_SEE, TAKEN, NO_ANSWER, NOT_OPEN, MAP_TAKEN, DID_NOT_OPEN, CLOSED, LOST_DISPLAY, REFUSED, INTERRUPTED,
    /** Nothing was given back: the map is there without them. */
    NO_WIDGETS,
}

/**
 * [view]: what was asked for. [shown]: what the deck has put on the cluster and not taken back. The car's navigation view is up for as
 * long as it is not [ClusterView.CAR], as far as the deck knows: the car does not tell.
 */
data class ClusterState(
    val view: ClusterView = ClusterView.CAR,
    val phase: Phase = Phase.CAR,
    val shown: ClusterView = ClusterView.CAR,
    val problem: Problem? = null,
    /** The package that uses the cluster, with [Problem.TAKEN]. */
    val by: String? = null,
    /** When [view] was tapped. */
    val since: Long = 0,
    /** When it was last seen in its place. */
    val seenAt: Long = 0,
    /** The other map has a window there too. */
    val beside: Boolean = false,
) {
    /** [overMap]: the user wants widgets over a map. */
    fun drawsWidgets(overMap: Boolean) =
        shown != ClusterView.CAR && phase != Phase.LEAVING && (shown == ClusterView.WIDGETS || overMap)
}

/** A map app that has a window of its own for the cluster. Only the builds patched for the car do. */
class ClusterApp(val packageName: String, val activity: String) {
    /** What the system calls that window. */
    val window = "$packageName/$activity"
}

val CLUSTER_APPS = mapOf(
    ClusterView.WAZE to ClusterApp("com.carlosrpg.waze", "com.carlosrpg.wazenotify.ClusterMainActivity"),
    ClusterView.GOOGLE_MAPS to ClusterApp("com.google.android.apps.maps", "com.carlosrpg.mapscluster.ClusterMapsActivity"),
)

/** What the system calls the window of the widgets. */
internal const val WIDGETS_TITLE = "CarDeck cluster"

const val QUICK_SETTINGS = "com.carlosrpg.cherry.quicksettings"

/** They ask the car for the cluster too, or are put there by [QUICK_SETTINGS]. The second one is Android Auto patched for the cluster. */
private val RIVALS = setOf(QUICK_SETTINGS, "com.carlosrpg.autosink") + PROJECTIONS

data class ClusterWindow(val title: String, val packageName: String, val display: Int, val visible: Boolean = true)

/** [display]: the cluster's. [connected]: the car takes requests. [windows]: of every display; null: unknown. */
data class Look(
    val display: Int?,
    val connected: Boolean,
    val windows: List<ClusterWindow>?,
    /** The maps that can be shown. */
    val installed: Set<ClusterView>,
    /** Packages that did not come with the car: what the car itself keeps on that display is not known. */
    val added: Set<String> = emptySet(),
) {
    private val there get() = windows.orEmpty().filter { it.display == display }

    fun has(view: ClusterView) = there.any { it.title == CLUSTER_APPS[view]?.window }

    /** Also when another app has them hidden for a moment. */
    val hasWidgets get() = there.any { it.packageName == OWN && it.title == WIDGETS_TITLE }

    /** Both maps close their window on the cluster when they have no other. */
    fun isOpen(view: ClusterView) =
        windows.orEmpty().any { it.display != display && it.title.startsWith("${CLUSTER_APPS[view]?.packageName}/") }

    fun rival() = there.filter { it.visible && it.packageName != OWN }.find { w ->
        w.packageName in RIVALS ||
            w.packageName in added && w.title.startsWith("${w.packageName}/") && CLUSTER_APPS.values.none { it.window == w.title }
    }?.packageName
}

sealed interface ClusterEvent {
    data class Tap(val view: ClusterView, val at: Long) : ClusterEvent
    data class Looked(val look: Look) : ClusterEvent
    data class Failed(val problem: Problem) : ClusterEvent

    /** The car was asked for its own panel. [sent] false: it is not connected. */
    data class GaveBack(val sent: Boolean) : ClusterEvent

    /** The process was killed with [view] on the cluster, [kills] times since a tap. [sameStart] false: the car has started again since. */
    data class Recovered(val view: ClusterView, val sameStart: Boolean, val kills: Int) : ClusterEvent

    /** While the car has not taken its panel back. */
    data object Retry : ClusterEvent

    /** The system refused the widgets' window. */
    data object NotDrawn : ClusterEvent

    /** The user has switched the widgets over the map on or off. */
    data object Redraw : ClusterEvent
}

sealed interface ClusterStep {
    /** Keep, for the case of a kill, that something is there. */
    data object Remember : ClusterStep
    data object Forget : ClusterStep

    /** Add or remove the widgets' window, as [ClusterState.drawsWidgets] says. */
    data object Draw : ClusterStep

    /** Ask the car for the cluster's navigation view. Asked again while it is up, the cluster leaves it. */
    data object Ask : ClusterStep
    data object GiveBack : ClusterStep

    /** Open the window of a map on the cluster, or bring it to the front there. */
    data class Start(val view: ClusterView) : ClusterStep

    /** Google Maps' window is never closed: opened again during a route it would not show the route, and Maps opens it by itself anyway. */
    data object CloseWaze : ClusterStep
}

/**
 * What the cluster does next. Only a tap leads to [ClusterStep.Ask], after a look that found nothing against it; everything that goes wrong
 * leads to [ClusterStep.GiveBack], which is tried until it goes out.
 */
fun ClusterState.on(event: ClusterEvent, now: Long): Pair<ClusterState, List<ClusterStep>> = when (event) {
    is ClusterEvent.Tap -> when {
        // Also when the deck has nothing there: another app may have, and this is the way out.
        event.view == ClusterView.CAR -> giveBack()
        // Its request to the car may still be due, and what is opened now would be behind the car's panel.
        phase == Phase.LEAVING -> stay()
        event.view == view && (phase == Phase.OPENING || phase == Phase.ON) -> stay()
        else -> copy(view = event.view, phase = Phase.CHECKING, problem = null, by = null, since = event.at).stay()
    }
    is ClusterEvent.Looked -> when (phase) {
        Phase.CAR -> stay()
        Phase.CHECKING -> checked(event.look, now)
        Phase.OPENING, Phase.ON -> watched(event.look, now)
        Phase.LEAVING -> stay()
    }
    is ClusterEvent.Failed -> if (phase == Phase.LEAVING) stay() else end(event.problem)
    is ClusterEvent.GaveBack -> if (!event.sent && shown != ClusterView.CAR) stay() else {
        ClusterState(problem = problem ?: Problem.NO_ANSWER.takeIf { !event.sent }, by = by) to listOf(ClusterStep.Forget)
    }
    is ClusterEvent.Recovered -> copy(view = event.view, phase = Phase.ON, shown = event.view, seenAt = now).let {
        if (event.sameStart && event.kills <= MOST_KILLS) it to listOf(ClusterStep.Draw)
        else it.giveBack(Problem.INTERRUPTED.takeIf { event.sameStart })
    }
    ClusterEvent.Redraw -> copy(problem = problem.takeIf { it != Problem.NO_WIDGETS }) to listOf(ClusterStep.Draw)
    ClusterEvent.Retry -> this to if (phase == Phase.LEAVING) listOf(ClusterStep.GiveBack) else emptyList()
    ClusterEvent.NotDrawn -> if (shown in CLUSTER_APPS) copy(problem = Problem.NO_WIDGETS).stay() else end(Problem.REFUSED)
}

private fun ClusterState.stay() = this to emptyList<ClusterStep>()

private fun ClusterState.giveBack(problem: Problem? = null, by: String? = null) =
    copy(view = ClusterView.CAR, phase = Phase.LEAVING, problem = problem, by = by) to
        listOf(ClusterStep.Draw, ClusterStep.GiveBack, ClusterStep.CloseWaze)

/** With nothing on the cluster there is nothing to undo, and the car is asked nothing. */
private fun ClusterState.end(problem: Problem, by: String? = null) =
    if (shown == ClusterView.CAR) ClusterState(problem = problem, by = by).stay() else giveBack(problem, by)

private fun ClusterState.checked(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> {
    val rival = look.rival()
    val problem = when {
        view in CLUSTER_APPS && view !in look.installed -> Problem.NO_APP
        look.display == null -> Problem.NO_DISPLAY
        look.windows == null -> Problem.CANNOT_SEE
        rival != null -> Problem.TAKEN
        !look.connected -> Problem.NO_ANSWER
        view in CLUSTER_APPS && !look.isOpen(view) -> Problem.NOT_OPEN
        // The one that opened it has asked for the view, and a second request would end it. Maps opens its window by itself.
        view == ClusterView.WAZE && shown != view && look.has(view) -> Problem.MAP_TAKEN
        else -> null
    }
    return when {
        problem == null && now - since <= LATE_MS -> open(look, now)
        // A window that is just closing, or a service that is just connecting.
        now - since < PATIENCE_MS -> stay()
        // What is there works: only the new choice does not.
        shown != ClusterView.CAR && (problem == null || problem in OF_THE_CHOICE) ->
            copy(view = shown, phase = Phase.ON, problem = problem ?: Problem.NO_ANSWER, seenAt = now).stay()
        else -> end(problem ?: Problem.NO_ANSWER, rival)
    }
}

private val OF_THE_CHOICE = setOf(Problem.NO_APP, Problem.NOT_OPEN, Problem.MAP_TAKEN)

private fun ClusterState.open(look: Look, now: Long) = copy(
    phase = if (view in CLUSTER_APPS) Phase.OPENING else Phase.ON, shown = view, seenAt = now, beside = look.hasOther(view),
) to buildList {
    add(ClusterStep.Remember)
    add(ClusterStep.Draw)
    if (shown == ClusterView.CAR) add(ClusterStep.Ask)
    if (view in CLUSTER_APPS) add(ClusterStep.Start(view))
    if (shown == ClusterView.WAZE && view != shown) add(ClusterStep.CloseWaze)
}

private fun ClusterState.watched(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> {
    val rival = look.rival()
    val other = look.hasOther(view)
    return when {
        look.display == null -> end(Problem.LOST_DISPLAY)
        look.windows == null -> if (now - seenAt > OPEN_MS) end(Problem.CANNOT_SEE) else stay()
        rival != null -> end(Problem.TAKEN, rival)
        view == ClusterView.WIDGETS -> when {
            look.hasWidgets -> copy(seenAt = now).stay()
            now - seenAt > GONE_MS -> end(Problem.REFUSED)
            else -> stay()
        }
        // The other map has just opened its window over this one.
        look.has(view) -> copy(phase = Phase.ON, seenAt = now, beside = other) to
            if (other && !beside) listOf(ClusterStep.Start(view)) else emptyList()
        phase == Phase.OPENING -> if (now - seenAt > OPEN_MS) end(Problem.DID_NOT_OPEN) else stay()
        else -> if (now - seenAt > GONE_MS) end(Problem.CLOSED) else stay()
    }
}

private fun Look.hasOther(view: ClusterView) = CLUSTER_APPS.keys.any { it != view && has(it) }

/**
 * From the text of `dumpsys window windows` of Android 11. Null when it is not whole, or one window in it cannot be read: that one could be
 * a rival's. The report has other lists of windows after this one, which do not count, and [END] is written after them all.
 */
fun windowsFrom(dump: String): List<ClusterWindow>? {
    val blocks = mutableListOf<MutableList<String>>()
    var inside = false
    var whole = false
    for (line in dump.lineSequence()) {
        when {
            line.startsWith("  Window #") -> {
                blocks += mutableListOf(line)
                inside = true
                whole = false
            }
            line.isBlank() -> Unit
            line.startsWith("    ") -> if (inside) blocks.last() += line
            else -> {
                inside = false
                if (line.startsWith(END)) whole = true
            }
        }
    }
    return if (whole && blocks.isNotEmpty()) blocks.map { windowFrom(it) ?: return null } else null
}

private fun windowFrom(block: List<String>): ClusterWindow? {
    fun first(what: Regex) = block.firstNotNullOfOrNull { what.find(it)?.groupValues?.get(1) }
    return ClusterWindow(
        first(WINDOW) ?: return null, first(PACKAGE) ?: return null, first(DISPLAY)?.toIntOrNull() ?: return null,
        visible = (first(VISIBLE) ?: return null).toBoolean(),
    )
}

private const val OWN = "com.carlosrpg.cardeck"
private val WINDOW = Regex("""^\s*Window #\d+ Window\{\S+ u\d+ (.*)\}:$""")
private val DISPLAY = Regex("""^\s*mDisplayId=(\d+)""")
private val VISIBLE = Regex("""^\s*isVisible=(true|false)""")
private const val END = "  mGlobalConfiguration="
private val PACKAGE = Regex("""^\s*mOwnerUid=.*\bpackage=(\S+)""")

private const val PATIENCE_MS = 3_000L
/** A request that could not go out by then is not wanted any more. */
private const val LATE_MS = 5_000L
/** A map that starts cold on the car. */
private const val OPEN_MS = 15_000L
private const val GONE_MS = 3_000L
private const val MOST_KILLS = 2
