package com.carlosrpg.cardeck.window

import com.carlosrpg.cardeck.model.PxRect

/** Which of the deck's apps have left their place: closed by Back or crashed. Only for good: windows go and come while they change. */
class Lost {
    private val since = HashMap<String, Long>()

    /** Gone for longer than a change of windows takes. */
    var apps = emptySet<String>()
        private set

    /** [app] cannot be seen now, for good or not. */
    fun isMissing(app: String) = app in since

    /**
     * Call it on every look at the screen; true: [apps] has changed. [places]: the apps that came, and where each is. Another package in
     * a place is a screen of its app, but not one of [others]: apps that were there before, and show again when the one over them closes.
     */
    fun look(places: Map<String, PxRect>, windows: List<AppWindow>, others: Set<String>, now: Long): Boolean {
        val missing = places.filter { (app, at) ->
            windows.none { it.packageName == app || it.packageName !in others && at.holds(it.bounds) }
        }.keys
        since.keys.retainAll(missing)
        missing.forEach { since.putIfAbsent(it, now) }
        val before = apps
        apps = since.filterValues { now - it >= GONE_MS }.keys.toSet()
        return apps != before
    }

    fun clear() {
        since.clear()
        apps = emptySet()
    }

    private companion object {
        /** Longer than the car's own windows take to change places. */
        const val GONE_MS = 1_000L
    }
}
