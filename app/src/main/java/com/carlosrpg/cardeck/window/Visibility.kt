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
 * Whether [app] is still seen where the deck put it, at [at]. To move an app also brings it to the front, so one that the user has sent
 * away, or that has another window over it, must be left alone. [windows]: topmost first; null: unknown.
 */
fun isInPlace(windows: List<AppWindow>?, app: String, at: PxRect): Boolean {
    val top = windows?.firstOrNull { it.bounds.overlaps(at) } ?: return false
    return top.packageName == app && top.bounds.near(at)
}

/** CarPlay and Android Auto on this head unit. */
internal val PROJECTIONS = setOf("com.desaysv.vehicle.carplayapp", "com.google.android.projection.sink")
