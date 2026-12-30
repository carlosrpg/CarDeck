package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect

/**
 * The apps the deck was still opening when it was cut short, by another layout, the camera or another app. They may come up at any
 * moment, even full screen, and then the backdrop has to cover them; an app the user has opened must be left alone.
 */
class Leftovers {
    private val cells = HashMap<String, PxRect>()
    private var until = 0L

    /** Something that is not the deck's has been in front since the cut. */
    private var stranger = false

    /** Times the backdrop was asked for since the deck was last visible, and when it may be again. */
    private var covers = 0
    private var coverAt = 0L

    val packages: Set<String> get() = cells.keys

    /** [apps]: packages and the places they were asked to come to. */
    fun cut(apps: Map<String, PxRect>, now: Long) {
        if (apps.isEmpty()) return
        cells += apps
        until = now + LATE_MS
        covers = 0
    }

    /**
     * Whether the backdrop has to come up: the deck is hidden, and only by apps that it opened itself. [placed]: apps in their place.
     * Call it on every look at the screen: the time to forget the apps runs only while the deck is visible.
     */
    fun toCover(reason: HideReason?, apps: List<AppWindow>, placed: Map<String, PxRect>, now: Long): Boolean {
        if (reason == null) {
            stranger = false
            covers = 0
            if (now >= until) cells.clear()
            return false
        }
        if (cells.isEmpty()) return false
        until = now + LATE_MS
        // An owner that is not known yet: decided at the next look.
        if (reason != HideReason.OTHER_APP || apps.isEmpty() || apps.any { it.packageName == null }) return false
        val ours = placed + cells
        if (apps.any { w -> w.packageName !in ours && ours.values.none { it.holds(w.bounds) } }) {
            stranger = true
            return false
        }
        // After another app, a full-screen one may be the user's choice; one in its cell is still ours.
        if (stranger && apps.any { w -> ours.values.none { it.holds(w.bounds) } }) return false
        // One that comes back over the backdrop again and again is left there.
        if (now < coverAt || covers == MAX_COVERS) return false
        coverAt = now + COVER_AGAIN_MS
        covers++
        return true
    }

    fun clear() = cells.clear()

    private companion object {
        const val LATE_MS = 15_000L
        const val COVER_AGAIN_MS = 1_000L
        const val MAX_COVERS = 5
    }
}
