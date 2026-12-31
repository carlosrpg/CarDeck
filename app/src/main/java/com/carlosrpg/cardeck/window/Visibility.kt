package com.carlosrpg.cardeck.window

import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.model.PxRect

/** [packageName] is null until the system has told whose window it is. */
data class AppWindow(val packageName: String?, val bounds: PxRect)

/** What the accessibility service sees on the centre display, topmost first, without our own windows. */
data class ScreenState(val apps: List<AppWindow>, val keyboard: PxRect?)

enum class HideReason { REVERSE, CAMERA, CAR_UNKNOWN, OWN_PAGE, PROJECTION, OTHER_APP, SCREEN_UNKNOWN }

/**
 * Why no window of ours may be on screen now; null: they may. Safety first, and what cannot be told counts as a reason.
 * [placed]: the deck's apps and where each one is. [arranging]: apps being moved now, which may be anywhere for
 * a moment, and where they are going. Another package inside a cell is a screen of the app there: a sign-in, a permission prompt.
 */
fun hideReason(
    gear: Gear,
    camera: Camera,
    screen: ScreenState?,
    placed: Map<String, PxRect>,
    arranging: Map<String, PxRect>,
    ownPage: Boolean,
): HideReason? {
    if (gear == Gear.R) return HideReason.REVERSE
    if (camera == Camera.ON || camera == Camera.LOST && gear != Gear.P) return HideReason.CAMERA
    // In park a silent camera is not a danger, and without this a car that never answers could not show the deck at all.
    if (gear == Gear.UNKNOWN || camera == Camera.SILENT && gear != Gear.P) return HideReason.CAR_UNKNOWN
    if (ownPage) return HideReason.OWN_PAGE
    if (screen == null) return HideReason.SCREEN_UNKNOWN
    val foreign = screen.apps.filter { w ->
        // While apps are being opened, a window whose owner is not known yet is taken for one of them.
        val ours = if (w.packageName == null) arranging.isNotEmpty() else w.packageName in arranging
        !ours && (placed.values + arranging.values).none { it.holds(w.bounds) }
    }
    return when {
        foreign.isEmpty() -> null
        foreign.any { it.packageName in PROJECTIONS } -> HideReason.PROJECTION
        else -> HideReason.OTHER_APP
    }
}

/**
 * The windows of the layout's own apps that the deck does not know in their places, because it was stopped from waiting for them: a page
 * that opens while the apps are being placed does that. [cells]: where the layout has each app; also for a window whose owner is not told
 * yet. Never one that may be over the whole screen, however large its window is: those in [whole], and the projections.
 */
fun List<AppWindow>.cutShort(cells: Map<String, PxRect>, whole: Set<String>, usable: PxRect): Map<String, PxRect> = filter { w ->
    if (w.packageName == null) cells.values.any(w.bounds::near)
    else w.packageName in cells.keys - whole - PROJECTIONS && !w.bounds.holds(usable)
}.associate { (it.packageName ?: "") to it.bounds }

/**
 * The screen for [hideReason]. While the deck itself moves apps Android may tell nothing for a moment, and then the last thing seen still
 * counts, for [GRACE_MS]; a deck that hid would cut the move off and start it over. At any other time unknown is unknown at once.
 */
class LastSeen {
    private var seen: ScreenState? = null
    private var at = 0L

    /** On every look. [moving]: the deck can be seen, and is moving apps or has just done so. */
    fun look(screen: ScreenState?, moving: Boolean, now: Long): ScreenState? {
        if (screen != null) at = now
        if (screen != null || !moving || now - at >= GRACE_MS) seen = screen
        return seen
    }

    companion object {
        const val GRACE_MS = 4_000L
    }
}

/**
 * Android's own question about an update. It is a dialog, and one that lies inside an app's cell would pass for a screen of that app, or be
 * under a page of ours and not be seen at all. So the deck gets out of its way when it is asked for, and stays away while it is there.
 */
class Question {
    private var app: String? = null
    private var at = 0L

    /** [app]: the one that shows it. */
    fun asked(app: String, now: Long) {
        this.app = app
        at = now
    }

    fun answered() {
        app = null
    }

    fun isInFront(windows: List<AppWindow>, now: Long) =
        app != null && (now - at < COMES_MS || windows.any { it.packageName == app })

    companion object {
        /** The time it may take to come. */
        const val COMES_MS = 5_000L
    }
}

/**
 * Whether [app] is still seen where the deck put it, at [at]. To move an app also brings it to the front, so one that the user has sent
 * away, or that has another window over it, must be left alone. [windows]: topmost first; null: unknown.
 */
fun isInPlace(windows: List<AppWindow>?, app: String, at: PxRect): Boolean {
    val top = windows?.firstOrNull { it.bounds.overlaps(at) } ?: return false
    return top.packageName == app && top.bounds.near(at)
}

/** CarPlay and Android Auto on this head unit. */
internal val PROJECTIONS = setOf("com.desaysv.vehicle.carplayapp", "com.google.android.projection.sink")
