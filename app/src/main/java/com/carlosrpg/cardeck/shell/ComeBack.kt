package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.window.AppWindow
import com.carlosrpg.cardeck.window.holds

/**
 * What the deck keeps for the case that its process is killed. [open]: the user has it open. [front]: it had the screen, not an app that
 * the user had put there. [returns]: when it last came back by itself, in time since the car started.
 */
data class Past(val open: Boolean = false, val front: Boolean = false, val returns: List<Long> = emptyList())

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
 * Whether the deck may come in front of [windows], topmost first, without being asked: the user may have opened something while it was
 * gone. Its own apps still float there, and under them is whatever was behind it. Null: not known yet, so wait. [home]: the car's launcher.
 */
fun mayCover(windows: List<AppWindow>, usable: PxRect, home: String?): Boolean? {
    val top = windows.firstOrNull()?.takeIf { it.bounds.holds(usable) } ?: return true
    return top.packageName?.let { it == home }
}

private const val MOST = 3
private const val SPAN_MS = 10 * 60_000L
