package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.window.AppWindow
import com.carlosrpg.cardeck.window.HideReason
import com.carlosrpg.cardeck.window.holds

/**
 * What the deck keeps for the case that its process is killed. [open]: the user has it open. [front]: it had the screen, not an app that
 * the user had put there. [returns]: when it last came back by itself, in time since the car started. [apps]: every package that the deck
 * has put on the screen since it was opened, for another layout or in the centre too: their windows stay open without it. [whole]: those
 * that did not come to their place, and may be over the whole screen behind the backdrop.
 */
data class Past(
    val open: Boolean = false,
    val front: Boolean = false,
    val returns: List<Long> = emptyList(),
    val apps: Set<String> = emptySet(),
    val whole: Set<String> = emptySet(),
)

/** [BEHIND]: open again, but only seen when the app in front goes. */
enum class ComeBack { NO, BEHIND, FRONT }

/** What a new process does without being asked, and what it has to keep of that. A deck that is killed again and again gives up. */
fun Past.comeBack(now: Long): Pair<ComeBack, Past> {
    if (!open) return ComeBack.NO to this
    // One from before the car's last start may be later than now.
    val recent = returns.filter { now - it in 0 until SPAN_MS }
    if (recent.size >= MOST) return ComeBack.NO to Past()
    return (if (front) ComeBack.FRONT else ComeBack.BEHIND) to copy(returns = recent + now)
}

/**
 * After a look at the screen, for a kill that may follow. [alone]: only the deck's own apps have hidden it. [raising]: the deck still
 * waits to come up, so what is in front is not what the user put over it.
 */
fun Past.seen(reason: HideReason?, alone: Boolean, raising: Boolean) = when {
    raising -> this
    reason == null -> copy(front = true)
    reason == HideReason.OTHER_APP -> copy(front = alone)
    else -> this
}

/**
 * Whether the deck may come in front of [windows], topmost first, without being asked: the user may have opened something while it was
 * gone. The apps of [past] and of the [cards] still float there, and under them is whatever was behind it. Any other small window may be
 * a dialog of what the user opened. Null: not known yet, so wait. [home]: the car's launcher.
 */
fun mayCover(windows: List<AppWindow>, usable: PxRect, home: String?, past: Past, cards: Set<String>): Boolean? {
    val top = windows.firstOrNull() ?: return true
    val owner = top.packageName ?: return null
    return if (top.bounds.holds(usable)) owner == home || owner in past.whole else owner in past.apps || owner in cards
}

private const val MOST = 3
private const val SPAN_MS = 10 * 60_000L
