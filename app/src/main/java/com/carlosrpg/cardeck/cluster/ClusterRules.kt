package com.carlosrpg.cardeck.cluster

import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.window.PROJECTIONS

/**
 * [CAR]: the deck has nothing there: the car's own panel, or another app. [CHECKING]: tapped, and nothing sent yet. [LEAVING]: the car has
 * not taken its panel back yet. [RECOVERING]: the process was killed, and what is there now has not been seen yet. [YIELDED]: another app
 * has the cluster, in the navigation view that the deck asked for, which nobody may give back when that app goes.
 */
enum class Phase { CAR, CHECKING, OPENING, ON, LEAVING, RECOVERING, YIELDED }

/** Why the cluster does not have what was asked. */
enum class Problem {
    NO_APP, NO_DISPLAY, NO_ANSWER, NOT_OPEN, DID_NOT_OPEN, CLOSED, LOST_DISPLAY, REFUSED, INTERRUPTED,
    /** Nothing is asked of the car, as another app may have the cluster. */
    CANNOT_SEE,
    /** What was asked for was never seen to open, and was given back. */
    UNCHECKED,
    /** Another app came, or its window stayed over the one asked for. The cluster is left to it. */
    TAKEN, COVERED,
    /** Nothing was given back: the map is there without them. */
    NO_WIDGETS,
}

/**
 * [view]: what was asked for. [shown]: what the deck has put on the cluster, and neither taken back nor left to another app. The car's
 * navigation view is up for as long as it is not [ClusterView.CAR], as far as the deck knows: the car does not tell.
 */
data class ClusterState(
    val view: ClusterView = ClusterView.CAR,
    val phase: Phase = Phase.CAR,
    val shown: ClusterView = ClusterView.CAR,
    val problem: Problem? = null,
    /** The package that has the cluster, with [Problem.TAKEN] and [Problem.COVERED]. */
    val by: String? = null,
    /** When [view] was tapped. */
    val since: Long = 0,
    /** When it was last seen in its place; while [Phase.YIELDED], when another app was last there or could have been. */
    val seenAt: Long = 0,
    /** The packages of the other apps there that the deck knows of, topmost first: one that is new, or has come up, takes the cluster. */
    val known: List<String> = emptyList(),
    /** The car's navigation view can be up without the deck having the cluster. */
    val maybeUp: Boolean = false,
    /** While [Phase.RECOVERING]: what is still there stays. */
    val keep: Boolean = false,
) {
    /** [overMap]: the user wants widgets over a map. */
    fun drawsWidgets(overMap: Boolean) = shown != ClusterView.CAR &&
        phase != Phase.LEAVING && phase != Phase.RECOVERING && (shown == ClusterView.WIDGETS || overMap)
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

/** [overlay]: drawn over the apps, as widgets are, and not in their place. */
data class ClusterWindow(
    val title: String, val packageName: String, val display: Int, val visible: Boolean = true, val overlay: Boolean = false,
)

/** [display]: the cluster's. [connected]: the car takes requests. [windows]: of every display, topmost first; null: unknown. */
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

    /**
     * The windows of other apps than [view]'s, hidden ones too. What the car itself keeps on that display is not known: of the packages
     * that came with it only the windows of activities and the phone projections count.
     */
    fun others(view: ClusterView) = there.filter {
        it.packageName != OWN && it.packageName != CLUSTER_APPS[view]?.packageName &&
            (it.title.startsWith("${it.packageName}/") || it.packageName in added || it.packageName in PROJECTIONS)
    }

    /** The app in front of [view]'s window. Widgets over it do not hide it. */
    fun over(view: ClusterView): ClusterWindow? {
        val ours = there.indexOfFirst { it.title == CLUSTER_APPS[view]?.window }
        return others(view).find { it.visible && !it.overlay && there.indexOf(it) < ours }
    }
}

sealed interface ClusterEvent {
    data class Tap(val view: ClusterView, val at: Long) : ClusterEvent
    data class Looked(val look: Look) : ClusterEvent
    data class Failed(val problem: Problem) : ClusterEvent

    /** The car was asked for its own panel. [sent] false: it is not connected. */
    data class GaveBack(val sent: Boolean) : ClusterEvent

    /** The process was killed with [view] on the cluster, [kills] times since a tap. [sameStart] false: the car has started again since. */
    data class Recovered(val view: ClusterView, val sameStart: Boolean, val kills: Int, val known: List<String> = emptyList()) :
        ClusterEvent

    /** While the car has not taken its panel back. */
    data class Retry(val look: Look) : ClusterEvent

    /** The deck closes. */
    data class Leave(val look: Look) : ClusterEvent

    /** The system refused the widgets' window. */
    data object NotDrawn : ClusterEvent

    /** The user has switched the widgets over the map on or off. */
    data object Redraw : ClusterEvent
}

sealed interface ClusterStep {
    /** Keep, for the case of a kill, what is there and which other apps are. */
    data object Remember : ClusterStep
    data object Forget : ClusterStep

    /** Add or remove the widgets' window, as [ClusterState.drawsWidgets] says. */
    data object Draw : ClusterStep

    /** Ask the car for the cluster's navigation view. Asked again while it is up, the cluster leaves it. */
    data object Ask : ClusterStep

    /** The same when the view may be up already: the car's own panel first, so that it is known not to be. */
    data object AskAgain : ClusterStep
    data object GiveBack : ClusterStep

    /** Open the window of a map on the cluster, or bring it to the front there. */
    data class Start(val view: ClusterView) : ClusterStep

    /** Google Maps' window is never closed: opened again during a route it would not show the route, and Maps opens it by itself anyway. */
    data object CloseWaze : ClusterStep
}

/**
 * What the cluster does next. Only a tap leads to a request for the view, after a look. What goes wrong with the deck's own view leads to
 * [ClusterStep.GiveBack], which is tried until it goes out. Another app that comes gets the cluster: the deck removes its widgets, asks the
 * car nothing, as that would take the view from that app, and comes back only with a tap. When nobody is left there, the view that the deck
 * had asked for is given back, once.
 */
fun ClusterState.on(event: ClusterEvent, now: Long): Pair<ClusterState, List<ClusterStep>> = when (event) {
    is ClusterEvent.Tap -> when {
        // Also when another app has the cluster: the user asks for it, and this is the way out.
        event.view == ClusterView.CAR -> giveBack()
        // Its request to the car may still be due, and what is opened now would be behind the car's panel.
        phase == Phase.LEAVING -> stay()
        event.view == view && phase == Phase.OPENING -> stay()
        else -> copy(view = event.view, phase = Phase.CHECKING, problem = null, by = null, since = event.at).stay()
    }
    is ClusterEvent.Looked -> when (phase) {
        Phase.CAR, Phase.LEAVING -> stay()
        Phase.CHECKING -> checked(event.look, now)
        Phase.OPENING, Phase.ON -> watched(event.look, now)
        Phase.RECOVERING -> recovered(event.look, now)
        Phase.YIELDED -> yielded(event.look, now)
    }
    is ClusterEvent.Failed -> if (phase == Phase.LEAVING) stay() else end(event.problem, now)
    is ClusterEvent.GaveBack -> if (!event.sent && shown != ClusterView.CAR) stay() else {
        ClusterState(problem = problem ?: Problem.NO_ANSWER.takeIf { !event.sent }, maybeUp = !event.sent) to listOf(ClusterStep.Forget)
    }
    is ClusterEvent.Recovered -> ClusterState(
        event.view, Phase.RECOVERING, event.view, seenAt = now, maybeUp = true, keep = event.sameStart && event.kills <= MOST_KILLS,
        known = if (event.sameStart) event.known else emptyList(),
        problem = Problem.INTERRUPTED.takeIf { event.sameStart && event.kills > MOST_KILLS },
    ).stay()
    ClusterEvent.Redraw -> copy(problem = problem.takeIf { it != Problem.NO_WIDGETS }) to listOf(ClusterStep.Draw)
    is ClusterEvent.Retry -> {
        val taker = if (phase == Phase.LEAVING) taker(event.look) else null
        when {
            taker != null -> stepAside(Problem.TAKEN, now, taker)
            phase == Phase.LEAVING -> this to listOf(ClusterStep.GiveBack)
            else -> stay()
        }
    }
    is ClusterEvent.Leave -> when {
        phase == Phase.LEAVING || phase == Phase.YIELDED -> stay()
        // The look that is due tells whose it is.
        phase == Phase.RECOVERING -> copy(keep = false).stay()
        shown == ClusterView.CAR -> nothing(null, now).stay()
        else -> (taker(event.look) ?: event.look.over(shown))?.let { stepAside(Problem.TAKEN, now, it) } ?: giveBack()
    }
    ClusterEvent.NotDrawn -> if (shown in CLUSTER_APPS) copy(problem = Problem.NO_WIDGETS).stay() else end(Problem.REFUSED, now)
}

private fun ClusterState.stay() = this to emptyList<ClusterStep>()

private fun ClusterState.giveBack(problem: Problem? = null) =
    copy(view = ClusterView.CAR, phase = Phase.LEAVING, problem = problem, by = null) to
        listOf(ClusterStep.Draw, ClusterStep.GiveBack, ClusterStep.CloseWaze)

/** Nothing of the deck is there. The view can still be up because the deck asked for it. */
private fun ClusterState.nothing(problem: Problem?, now: Long) =
    if (maybeUp) ClusterState(phase = Phase.YIELDED, problem = problem, seenAt = now, maybeUp = true) else ClusterState(problem = problem)

/** With nothing of the deck on the cluster there is nothing to undo, and the car is asked nothing. */
private fun ClusterState.end(problem: Problem, now: Long) =
    if (shown == ClusterView.CAR) nothing(problem, now).stay() else giveBack(problem)

/** The deck's own window is gone. Another app that shows now, as it was behind it, keeps the cluster. */
private fun ClusterState.lost(problem: Problem?, look: Look, now: Long) =
    look.others(shown).find { it.visible && !it.overlay }?.let { stepAside(Problem.TAKEN, now, it) } ?: giveBack(problem)

private fun stepAside(problem: Problem, now: Long, to: ClusterWindow? = null) =
    ClusterState(phase = Phase.YIELDED, problem = problem, by = to?.packageName, seenAt = now, maybeUp = true) to
        listOf(ClusterStep.Draw, ClusterStep.Forget)

/** By the package, as an app that was there can open more windows. */
private fun List<ClusterWindow>.packages() = map { it.packageName }.distinct()

/** Another app that came since the last look, or was behind and has come to the front. */
private fun ClusterState.taker(look: Look): ClusterWindow? {
    val others = look.others(shown)
    val order = others.packages()
    return others.find { window ->
        val was = known.indexOf(window.packageName)
        window.visible && (was < 0 || order.dropWhile { it != window.packageName }.any { known.indexOf(it) in 0 until was })
    }
}

/**
 * Any window counts, also one that only draws: QuickSettings shows its widgets there without a map while they are being placed. While its
 * setting "Widgets on the cluster" is on they stay there, so the view is then not given back by itself, and a kill while waiting ends this
 * watch. In doubt nothing is sent, as the page has a button for it.
 */
private fun ClusterState.yielded(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> = when {
    look.display == null || look.windows == null || look.others(ClusterView.CAR).any { it.visible } -> copy(seenAt = now).stay()
    now - seenAt > GONE_MS -> copy(problem = null) to listOf(ClusterStep.GiveBack)
    else -> stay()
}

private fun ClusterState.checked(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> {
    val problem = when {
        view in CLUSTER_APPS && view !in look.installed -> Problem.NO_APP
        look.display == null -> Problem.NO_DISPLAY
        look.windows == null -> Problem.CANNOT_SEE
        !look.connected -> Problem.NO_ANSWER
        view in CLUSTER_APPS && !look.isOpen(view) -> Problem.NOT_OPEN
        else -> null
    }
    return when {
        problem == null && now - since <= LATE_MS -> open(look, now)
        // A service that is just connecting.
        now - since < PATIENCE_MS -> stay()
        // What is there stays: only the new choice cannot be shown.
        shown != ClusterView.CAR && problem != Problem.NO_DISPLAY ->
            copy(view = shown, phase = Phase.ON, problem = problem ?: Problem.NO_ANSWER, seenAt = now).stay()
        else -> end(problem ?: Problem.NO_ANSWER, now)
    }
}

private fun ClusterState.open(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> {
    val another = when (shown) {
        // Google Maps opens its window by itself, and that one looks the same as one that another app has put there.
        ClusterView.CAR -> look.has(view) || look.others(view).isNotEmpty()
        else -> view == shown || taker(look) != null || look.over(shown) != null
    }
    return copy(
        phase = if (view in CLUSTER_APPS) Phase.OPENING else Phase.ON, shown = view, seenAt = now, maybeUp = false,
        known = look.others(view).packages(),
    ) to buildList {
        add(ClusterStep.Remember)
        add(ClusterStep.Draw)
        if (maybeUp || another) add(ClusterStep.AskAgain) else if (shown == ClusterView.CAR) add(ClusterStep.Ask)
        if (view in CLUSTER_APPS) add(ClusterStep.Start(view))
        if (shown == ClusterView.WAZE && view != shown) add(ClusterStep.CloseWaze)
    }
}

private fun ClusterState.watched(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> {
    val late = now - seenAt > OPEN_MS
    val gone = now - seenAt > GONE_MS
    if (look.display == null) return end(Problem.LOST_DISPLAY, now)
    if (look.windows == null) return when {
        !late -> stay()
        phase == Phase.OPENING -> end(Problem.UNCHECKED, now)
        // It may be another's by now: giving it back could take it from that one.
        else -> copy(problem = Problem.CANNOT_SEE).stay()
    }
    val taker = taker(look)
    val over = look.over(view)
    val next = copy(
        problem = problem.takeIf { it != Problem.CANNOT_SEE },
        // One that is hidden and new is not known yet: it counts when it shows.
        known = look.others(view).filter { it.visible || it.packageName in known }.packages(),
    )
    return when {
        taker != null -> stepAside(Problem.TAKEN, now, taker)
        phase == Phase.ON && over != null -> stepAside(Problem.TAKEN, now, over)
        view == ClusterView.WIDGETS -> when {
            look.hasWidgets -> next.copy(seenAt = now).stay()
            gone -> lost(Problem.REFUSED, look, now)
            else -> next.stay()
        }
        // On its way to the front, or the other app does not let it.
        over != null -> if (late) stepAside(Problem.COVERED, now, over) else next.stay()
        look.has(view) -> next.copy(phase = Phase.ON, seenAt = now).stay()
        phase == Phase.OPENING -> if (late) lost(Problem.DID_NOT_OPEN, look, now) else next.stay()
        else -> if (gone) lost(Problem.CLOSED, look, now) else next.stay()
    }
}

private fun ClusterState.recovered(look: Look, now: Long): Pair<ClusterState, List<ClusterStep>> {
    val other = taker(look) ?: look.over(view)
    return when {
        look.windows == null -> if (now - seenAt > OPEN_MS) stepAside(Problem.CANNOT_SEE, now) else stay()
        other != null -> stepAside(Problem.TAKEN, now, other)
        !keep -> lost(problem, look, now)
        look.display == null -> end(Problem.LOST_DISPLAY, now)
        view == ClusterView.WIDGETS || look.has(view) ->
            copy(phase = Phase.ON, seenAt = now, maybeUp = false, known = look.others(view).packages()) to listOf(ClusterStep.Draw)
        now - seenAt > GONE_MS -> lost(Problem.CLOSED, look, now)
        else -> stay()
    }
}

/**
 * From the text of `dumpsys window windows` of Android 11. Null when it is not whole, or one window in it cannot be read: that one could be
 * another app's. The report has other lists of windows after this one, which do not count, and [END] is written after them all.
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
        visible = (first(VISIBLE) ?: return null).toBoolean(), overlay = block.any(OVERLAY::containsMatchIn),
    )
}

private const val OWN = "com.carlosrpg.cardeck"
private val WINDOW = Regex("""^\s*Window #\d+ Window\{\S+ u\d+ (.*)\}:$""")
private val DISPLAY = Regex("""^\s*mDisplayId=(\d+)""")
private val VISIBLE = Regex("""^\s*isVisible=(true|false)""")
private val OVERLAY = Regex("""^\s*mAttrs=.*\bty=APPLICATION_OVERLAY\b""")
private const val END = "  mGlobalConfiguration="
private val PACKAGE = Regex("""^\s*mOwnerUid=.*\bpackage=(\S+)""")

private const val PATIENCE_MS = 3_000L
/** A request that could not go out by then is not wanted any more. */
private const val LATE_MS = 5_000L
/** A map that starts cold on the car. */
private const val OPEN_MS = 15_000L
private const val GONE_MS = 3_000L
private const val MOST_KILLS = 2
