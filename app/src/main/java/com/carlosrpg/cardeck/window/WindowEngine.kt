package com.carlosrpg.cardeck.window

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.carlosrpg.cardeck.model.PxRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** [app] as it was asked for; [bounds] where its window is, null when it is not on screen. */
data class AppReport(val app: String, val target: PxRect, val outcome: Outcome, val bounds: PxRect?, val steps: List<String>)

/** Where a window is after it was asked to move, and what kept the question from being asked at all. */
data class Moved(val bounds: PxRect?, val problem: String?) {
    fun verdict(target: PxRect) = when {
        problem != null -> "NOT TRIED: $problem"
        bounds?.near(target) == true -> "MOVES"
        else -> "REFUSED"
    }
}

/** How an app was asked to come: by the intent a launcher uses, or by moving the task it already has. */
private enum class Way { INTENT, TASK }

/**
 * Puts real apps in freeform windows over their cells, as docs/ARCHITECTURE.md says ("App windows"). An app with no task is started
 * with the launcher's own intent; one that has a task is moved by its id, since Android ignores new bounds in an intent for a window
 * that is already freeform. Neither makes a second task. Not yet seen on the car.
 */
class WindowEngine(
    private val context: Context,
    private val backdrop: Class<*>,
    /** What is on screen now; null: unknown. */
    private val look: () -> ScreenState?,
    private val tasks: Tasks,
) {
    private val one = Mutex()

    private val _placed = MutableStateFlow<Map<String, PxRect>>(emptyMap())
    /** The deck's apps on screen, by package, and where each is. */
    val placed: StateFlow<Map<String, PxRect>> = _placed.asStateFlow()

    private val _arranging = MutableStateFlow<Map<String, PxRect>>(emptyMap())
    /** Packages being moved now, which may be anywhere for a moment, and where to. */
    val arranging: StateFlow<Map<String, PxRect>> = _arranging.asStateFlow()

    /** Apps that were on the screen before those of the last [arrange], and may be under them: never a screen of theirs. */
    var others = emptySet<String>()
        private set
    private var last = emptySet<String>()

    /** The packages that the last [arrange] had to start. */
    private var started = emptySet<String>()
    private var probes = 0

    /** When the last move was asked for. */
    @Volatile private var movedAt: Long? = null

    /** Apps are being moved, or were a moment ago: Android may still be at it, and tell nothing of the windows meanwhile. */
    fun isMoving(now: Long) = _arranging.value.isNotEmpty() || movedAt?.let { now - it < AFTER_MOVE_MS } == true

    /**
     * Makes the screen show exactly these apps. [targets]: package name, or `package/class`, to pixels; they must not overlap. For a
     * zoomed card, or an app opened in the centre, ask for that one app over the centre; to return, ask for the layout again.
     * Cancel it freely: the next call starts from what is on screen. [usable] is the deck's area, to know a full-screen window.
     * [late]: packages of steps that were cut short, which may still come up and are not to be taken for a screen of another app.
     */
    suspend fun arrange(targets: Map<String, PxRect>, usable: PxRect, late: Set<String>): List<AppReport> = one.withLock {
        val components = withContext(Dispatchers.IO) { targets.keys.associateWith(::resolve) }
        val away = tasks.read().orEmpty().groupBy { it.packageName }.filterValues { all -> all.none { it.display == CENTRE } }.keys
        // Two names for one package would fight for its only window: the first keeps it.
        val byPackage = LinkedHashMap<String, String>()
        components.forEach { (app, c) -> if (c != null && c.packageName !in away) byPackage.putIfAbsent(c.packageName, app) }
        val places = byPackage.mapValues { targets.getValue(it.value) }
        val plan = Arrangement(places, usable)
        // Those still in place: another package there is a screen of theirs.
        val asked = places.filterTo(mutableMapOf()) { (p, at) -> _placed.value[p]?.near(at) == true }
        val outside = look()?.apps.orEmpty().filter { w -> asked.values.none { it.holds(w.bounds) } }.mapNotNull { it.packageName }
        // Asked again for the same apps: what was under them still is.
        val kept = if (byPackage.keys == last) others else emptySet()
        val before = kept + outside + _placed.value.keys + late - byPackage.keys
        others = before
        last = byPackage.keys.toSet()
        val ways = mutableMapOf<String, Way>()
        val steps = byPackage.keys.associateWith { mutableListOf<String>() }
        fun outcomeBounds() = byPackage.keys.mapNotNull { p -> plan.boundsOf(p)?.let { p to it } }.toMap()
        _arranging.value = places
        try {
            var checks = 0
            while (true) {
                val move = plan.next(attributed(known(), asked, before))
                if (move == null) {
                    // An app may still jump just after it settled (a splash screen, a second activity).
                    if (checks++ == 1) break
                    delay(SETTLE_MS)
                    continue
                }
                checks = 0
                val start = SystemClock.elapsedRealtime()
                val app = (move as? Move.Open)?.app
                val target = app?.let { plan.boundsOf(it) ?: places.getValue(it) }
                if (app != null) asked[app] = target!!
                var name = "backdrop"
                var patience = WRONG_MS
                val error = if (move is Move.Open) {
                    val (way, problem) = open(components.getValue(byPackage.getValue(move.app))!!, target!!, move.again, ways)
                    name = way.name.lowercase()
                    if (way == Way.TASK) patience = SLOW_MS
                    problem
                } else {
                    showBackdrop()
                }
                if (error != null && app != null) plan.refused(app)
                if (error == null) await(app, target, before, patience)
                val at = app?.let { a -> look()?.apps?.firstOrNull { it.packageName == a }?.bounds }
                val line = "$name ${SystemClock.elapsedRealtime() - start} ms" + (at?.let { " -> ${it.text()}" } ?: "") + (error?.let { " $it" } ?: "")
                Log.i(TAG, "${app ?: ""} $line")
                (app?.let { listOf(steps.getValue(it)) } ?: steps.values).forEach { it += line }
                _placed.value = outcomeBounds()
            }
            outcomeBounds().forEach { (p, at) -> refit(p, at) }
            started = ways.filterValues { it == Way.INTENT }.keys.toSet()
        } finally {
            _placed.value = outcomeBounds()
            _arranging.value = emptyMap()
        }
        targets.map { (app, target) ->
            val p = components[app]?.packageName
            when {
                p == null -> AppReport(app, target, Outcome.NOT_INSTALLED, null, emptyList())
                p in away -> AppReport(app, target, Outcome.ON_CLUSTER, null, emptyList())
                byPackage[p] != app -> AppReport(app, target, Outcome.REMOVED, null, emptyList())
                else -> AppReport(app, target, plan.outcome(p), plan.boundsOf(p), steps.getValue(p))
            }
        }
    }

    /** For apps that were only just started: their real screen may come after [arrange], and its layout is the one that counts. */
    suspend fun refitStarted() = one.withLock {
        _placed.value.filterKeys(started::contains).forEach { (p, at) -> refit(p, at) }
    }

    /** An app over everything, the car's bars too if it wants: one that cannot have a window, or a phone projection. Null, or the error. */
    suspend fun openFullScreen(app: String): String? {
        val component = resolve(app) ?: return "not installed"
        val id = taskOf(component.packageName)
        val whole = options(FULLSCREEN, null)
        return if (id == null) start(launcher(component), whole) else guarded("task $id") {
            context.getSystemService(ActivityManager::class.java).moveTaskToFront(id, 0, whole)
        }
    }

    /** The packages that are open on the centre display, topmost first. Null: the task list cannot be read. */
    suspend fun running(): List<String>? = tasks.read()?.filter { it.display == CENTRE && it.alive }?.map { it.packageName }?.distinct()

    /**
     * How high a title bar Android draws in a freeform window, by one of ours that comes up at [at] and goes at once; null: it cannot be
     * told, or Android has put the window elsewhere. Before the first app comes, when there is nothing in that place yet.
     */
    suspend fun titleBar(at: PxRect): Int? = one.withLock {
        // Until its owner is known the deck would take the window for another app's.
        _arranging.value = mapOf(context.packageName to at)
        ProbeActivity.seen.value = null
        ProbeActivity.wanted.value = ++probes
        try {
            // A task of its own each time: one that was cut short may still be closing.
            val intent = Intent(context, ProbeActivity::class.java).putExtra(ProbeActivity.TURN, probes)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            if (start(intent, options(FREEFORM, at)) != null) return null
            val seen = withTimeoutOrNull(PROBE_MS) { ProbeActivity.seen.filterNotNull().first() }
            Log.i(TAG, "title bar: $seen, asked ${at.text()}")
            seen?.takeIf { it.bounds.near(at) && it.titleBar < at.height / 2 }?.titleBar
        } finally {
            ProbeActivity.wanted.value = 0
            _arranging.value = emptyMap()
        }
    }

    /** For the diagnostics page: asks for a window that is already freeform to move, by its intent only, or by its task. */
    suspend fun tryMove(app: String, target: PxRect, byTask: Boolean): Moved = one.withLock {
        val component = resolve(app) ?: return Moved(null, "not installed")
        val p = component.packageName
        _arranging.value = mapOf(p to target)
        try {
            val id = if (byTask) taskOf(p) else null
            val problem = if (!byTask) launch(component, target) else if (id == null) "no task id" else moveTask(id, target)
            if (problem == null) await(p, target)
            val at = look()?.apps?.firstOrNull { it.packageName == p }?.bounds
            if (at != null) _placed.value = mapOf(p to at)
            Moved(at, problem)
        } finally {
            _arranging.value = emptyMap()
        }
    }

    /** How many tasks each of [packages] has; more than one is a duplicate. Null: the task list cannot be read. */
    suspend fun taskCounts(packages: Set<String>): Map<String, Int>? =
        tasks.read()?.let { all -> packages.associateWith { p -> all.count { it.packageName == p && it.display == CENTRE } } }

    /** An app that was given up has come to its place after all. */
    fun adopt(app: String, at: PxRect) {
        _placed.value += app to at
    }

    /** Forgets the apps: the deck no longer floats. */
    fun release() {
        _placed.value = emptyMap()
        others = emptySet()
        last = emptySet()
    }

    /** The backdrop in front of every app. Null, or what went wrong. */
    fun showBackdrop(): String? = start(
        Intent(context, backdrop).setAction(ACTION_COVER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        options(FULLSCREEN, null),
    )

    fun resolve(app: String): ComponentName? {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        ComponentName.unflattenFromString(app)?.let { query.component = it } ?: query.setPackage(app)
        return context.packageManager.queryIntentActivities(query, 0).firstOrNull()?.activityInfo?.let { ComponentName(it.packageName, it.name) }
    }

    /**
     * Android can leave an app that was moved without its title bar's inset: its first line is then under our header, and asking for the
     * same bounds again changes nothing. One line shorter and back makes it lay out anew.
     */
    private suspend fun refit(p: String, at: PxRect) {
        val id = taskOf(p) ?: return
        if (!isInPlace(look()?.apps, p, at)) return
        if (moveTask(id, at.copy(bottom = at.bottom - 1)) == null) moveTask(id, at)
    }

    /** By the app's task when it has one that can be known. [ways] keeps what was used for each package: [again] takes the other. */
    private suspend fun open(component: ComponentName, bounds: PxRect, again: Boolean, ways: MutableMap<String, Way>): Pair<Way, String?> {
        val p = component.packageName
        val id = taskOf(p)
        val before = ways[p]
        val way = when {
            id == null -> Way.INTENT
            before == null -> Way.TASK
            again -> if (before == Way.TASK) Way.INTENT else Way.TASK
            else -> before
        }
        ways[p] = way
        return way to if (way == Way.TASK) moveTask(id!!, bounds) else launch(component, bounds)
    }

    private suspend fun taskOf(p: String) = tasks.read()?.firstOrNull { it.packageName == p && it.display == CENTRE }?.id

    private fun launch(component: ComponentName, bounds: PxRect): String? =
        start(launcher(component).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT), options(FREEFORM, bounds))
            .also { movedAt = SystemClock.elapsedRealtime() }

    private fun launcher(component: ComponentName) =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The only call of an ordinary app that sets the bounds of another app's window. */
    private fun moveTask(id: Int, bounds: PxRect): String? = guarded("task $id") {
        context.getSystemService(ActivityManager::class.java).moveTaskToFront(id, 0, options(FREEFORM, bounds))
        movedAt = SystemClock.elapsedRealtime()
    }

    /** The keys are hidden API constants, the ones the car's launcher passes. */
    private fun options(mode: Int, bounds: PxRect?): Bundle = ActivityOptions.makeBasic()
        .apply { bounds?.let { launchBounds = Rect(it.left, it.top, it.right, it.bottom) } }
        .toBundle().apply {
            putInt("android.activity.windowingMode", mode)
            if (mode == FREEFORM) putBoolean("android.activity.forceFreeformWindowingMode", true)
        }

    private fun start(intent: Intent, options: Bundle) = guarded("$intent") { context.startActivity(intent, options) }

    private inline fun guarded(what: String, block: () -> Unit): String? = try {
        block()
        null
    } catch (e: RuntimeException) {
        // Not found, not allowed, or whatever the vendor's window manager throws back.
        Log.w(TAG, what, e)
        e.javaClass.simpleName
    }

    /** The windows as soon as they are known: an app that nobody can see now is not gone, and must not be opened again. */
    private suspend fun known(): List<AppWindow> {
        withTimeoutOrNull(LastSeen.GRACE_MS) { while (look() == null) delay(LOOK_MS) }
        return look()?.apps.orEmpty()
    }

    /**
     * Waits until the step on [app] shows its effect, or its time is up; null: until the backdrop covers all. One that stays in another
     * place for [patience] will not come.
     */
    private suspend fun await(app: String?, target: PxRect?, before: Set<String> = emptySet(), patience: Long = WRONG_MS) {
        val start = SystemClock.elapsedRealtime()
        var wrong: PxRect? = null
        var wrongSince = start
        delay(FIRST_LOOK_MS)
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val apps = look()?.apps
            if (app == null || target == null) {
                if (apps?.isEmpty() == true || now - start > BACKDROP_MS) return
            } else {
                val at = attributed(apps.orEmpty(), mapOf(app to target), before).filter { it.packageName == app }.map { it.bounds }
                if (at.any(target::near) || now - start > OPEN_MS) return
                val elsewhere = at.firstOrNull()
                if (elsewhere != wrong) {
                    wrong = elsewhere
                    wrongSince = now
                }
                // Still where it was: the system has ignored the bounds.
                if (elsewhere != null && now - wrongSince > patience) return
            }
            delay(LOOK_MS)
        }
    }

    companion object {
        private const val TAG = "DeckWindows"
        const val ACTION_COVER = "com.carlosrpg.cardeck.COVER"
        private const val CENTRE = 0
        private const val FULLSCREEN = 1
        private const val FREEFORM = 5
        private const val FIRST_LOOK_MS = 200L
        private const val LOOK_MS = 100L
        private const val SETTLE_MS = 700L
        private const val BACKDROP_MS = 2_000L
        /** A map app starting cold on the car can take this long to draw. */
        private const val OPEN_MS = 12_000L
        private const val PROBE_MS = 3_000L
        private const val WRONG_MS = 1_500L
        /** A move by the task does come, but late when the system is busy: 5.7 s was seen. Asked for again, the app is placed twice. */
        private const val SLOW_MS = 6_000L
        private const val AFTER_MOVE_MS = 5_000L
    }
}

fun PxRect.text() = "$left,$top ${width}x$height"
