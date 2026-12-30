package com.carlosrpg.cardeck.window

import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.model.PxRect

/** [packageName] is null until the system has told whose window it is. */
data class AppWindow(val packageName: String?, val bounds: PxRect)

/** What the accessibility service sees on the centre display, topmost first, without our own windows. */
data class ScreenState(val apps: List<AppWindow>, val keyboard: PxRect?)

/** The reversing and surround camera, as VDBus domain `rvc` tells it. */
enum class Camera {
    OFF, ON,

    /** Connected, and it does not say. */
    SILENT,

    /** The domain is not connected: only the gear counts. */
    NOT_CONNECTED,
}

enum class HideReason { REVERSE, CAMERA, CAR_UNKNOWN, OWN_PAGE, PROJECTION, OTHER_APP, SCREEN_UNKNOWN }

/** The VDBus status codes of `rvc`: 2 is on, for the picture ([video]) and for reversing ([reversing]). Unverified on the car. */
fun cameraFrom(connected: Boolean, video: Int?, reversing: Int?) = when {
    !connected -> Camera.NOT_CONNECTED
    video == 2 || reversing == 2 -> Camera.ON
    // One of the two saying "off" says nothing about the other.
    video == null || reversing == null -> Camera.SILENT
    else -> Camera.OFF
}

/**
 * Why no window of ours may be on screen now; null: they may. Safety first, and what cannot be told counts as a reason.
 * [placed]: the deck's apps and where each one is. [arranging]: apps being moved now, which may be anywhere for a moment.
 */
fun hideReason(
    gear: Gear,
    camera: Camera,
    screen: ScreenState?,
    placed: Map<String, PxRect>,
    arranging: Set<String>,
    ownPage: Boolean,
): HideReason? {
    if (gear == Gear.R) return HideReason.REVERSE
    if (camera == Camera.ON) return HideReason.CAMERA
    // In park a silent camera is not a danger, and without this a car that never answers could not show the deck at all.
    if (gear == Gear.UNKNOWN || camera == Camera.SILENT && gear != Gear.P) return HideReason.CAR_UNKNOWN
    if (ownPage) return HideReason.OWN_PAGE
    if (screen == null) return HideReason.SCREEN_UNKNOWN
    val foreign = screen.apps.filter { w ->
        // While apps are being opened, a window whose owner is not known yet is taken for one of them.
        val ours = if (w.packageName == null) arranging.isNotEmpty() else w.packageName in arranging
        !ours && placed.values.none { it.holds(w.bounds) }
    }
    return when {
        foreign.isEmpty() -> null
        foreign.any { it.packageName in PROJECTIONS } -> HideReason.PROJECTION
        else -> HideReason.OTHER_APP
    }
}

/** CarPlay and Android Auto on this head unit. */
private val PROJECTIONS = setOf("com.desaysv.vehicle.carplayapp", "com.google.android.projection.sink")
