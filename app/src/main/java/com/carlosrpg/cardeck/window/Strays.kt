package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect

/**
 * The deck hides when one of its own apps leaves its place, enlarged or dragged by whatever means. This says when to put it back: once,
 * and not again for a while, so that the deck can never fight the user or an app that insists. Never when another app is in front.
 */
class Strays {
    /** Since the deck was last visible, nothing but its own apps has hidden it. */
    var alone = false
        private set
    private var decided = false
    private var again = 0L

    /** Call it on every look at the screen. [placed]: the deck's apps, and where each belongs. */
    fun toReturn(reason: HideReason?, windows: List<AppWindow>, placed: Map<String, PxRect>, now: Long): Boolean {
        if (reason == null) {
            alone = true
            decided = false
            return false
        }
        // The windows, or the owner of one, are not known yet: decided at the next look.
        if (reason == HideReason.SCREEN_UNKNOWN || reason == HideReason.OTHER_APP && windows.any { it.packageName == null }) return false
        alone = alone && reason == HideReason.OTHER_APP &&
            windows.all { w -> w.packageName in placed || placed.values.any { it.holds(w.bounds) } }
        if (!alone || decided) return false
        // Also when it is too early: an app that has been left in front must not be taken away later.
        decided = true
        if (now < again) return false
        again = now + AGAIN_MS
        return true
    }

    /** An app is meant to be in front. */
    fun forget() {
        alone = false
    }

    private companion object {
        const val AGAIN_MS = 60_000L
    }
}
