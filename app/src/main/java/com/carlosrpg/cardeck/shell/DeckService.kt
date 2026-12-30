package com.carlosrpg.cardeck.shell

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.isDark
import com.carlosrpg.cardeck.window.AppReport
import com.carlosrpg.cardeck.window.Bars
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.DeckFrame
import com.carlosrpg.cardeck.window.HideReason
import com.carlosrpg.cardeck.window.Leftovers
import com.carlosrpg.cardeck.window.Outcome
import com.carlosrpg.cardeck.window.PaneHost
import com.carlosrpg.cardeck.window.Tasks
import com.carlosrpg.cardeck.window.WindowEngine
import com.carlosrpg.cardeck.window.hideReason
import com.carlosrpg.cardeck.window.text
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the deck shows between and around its bars. [apps] and [panes] are cells of the centre area that do not overlap; an app is a
 * package name. [missing] is drawn over the cell of an app that could not be put there.
 */
class Scene(
    val grid: Grid,
    val apps: Map<String, CellRect> = emptyMap(),
    val panes: Map<String, CellRect> = emptyMap(),
    /** The pane with a text field, while it is in use. */
    val focus: String? = null,
    val strip: @Composable () -> Unit,
    val rail: @Composable () -> Unit,
    val dock: @Composable () -> Unit,
    val pane: @Composable (String) -> Unit = {},
    val missing: @Composable (AppReport) -> Unit,
    /**
     * A sheet or a page: over the whole centre, above every pane and app, and taking every touch there. No app is moved while it is open.
     * [SHEET] is its name for [focus].
     */
    val sheet: (@Composable () -> Unit)? = null,
    /** The same scene for the grid the screen has now: cells belong to one grid. */
    val again: () -> Scene,
) {
    companion object {
        const val SHEET = "sheet"
    }
}

/** Owns every window of the deck, from "show" to "leave", and takes them off the screen whenever [hideReason] says so. */
class DeckService : LifecycleService(), SavedStateRegistryOwner {
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    /** [wanted]: the user has the deck open. [hidden]: why it is not on screen all the same. */
    data class State(val wanted: Boolean = false, val hidden: HideReason? = null)

    lateinit var engine: WindowEngine private set
    private lateinit var panes: PaneHost<DeckService>
    private var config = DeckConfig()
    private lateinit var loading: Job
    private var scene: Scene? = null
    private var arranging: Job? = null

    /** Where the apps were last asked to be; null: they have to be asked again. */
    private var asked: Map<String, PxRect>? = null
    private val leftovers = Leftovers()

    /** The backdrop has to come in front of what is there, as soon as the car and the permissions allow. */
    private var raise = false
    private var keyboard = false

    private val _arranged = MutableStateFlow<List<AppReport>?>(null)
    /** What became of each app of the scene; null: not all are placed yet. */
    val arranged: StateFlow<List<AppReport>?> = _arranged.asStateFlow()

    /** Replaces what the Home button does, for the diagnostics. */
    var onHome: (() -> Unit)? = null

    /** Replaces the setting for the diagnostics; null: the setting. */
    var coverOverride: Boolean? = null

    lateinit var frame: DeckFrame private set
    var bars = Bars()
        private set

    /** The car's Home button starts its own launcher, then sends this. */
    private val home = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val instead = onHome
            if (instead != null) instead() else if (config.answerHome) open(config, front = true)
        }
    }

    override fun onCreate() {
        savedState.performRestore(null)
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification())
        engine = WindowEngine(this, BackdropActivity::class.java, DeckAccessibilityService::current, Tasks(this, lifecycleScope))
        panes = PaneHost(this) { stopFloating() }
        measure()
        registerReceiver(home, IntentFilter(ACTION_HOME))
        deck.signals.start(lifecycleScope)
        loading = lifecycleScope.launch { config = deck.config.await() }
        lifecycleScope.launch {
            while (true) {
                check()
                // Also on every change of the window list, so that the deck leaves at once.
                val seen = DeckAccessibilityService.screen.value
                withTimeoutOrNull(CHECK_MS) { DeckAccessibilityService.screen.first { it !== seen } }
            }
        }
        // At once when the gear or the camera changes, too.
        lifecycleScope.launch { deck.signals.raw.collect { check() } }
        running.value = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_SHOW -> lifecycleScope.launch {
                loading.join()
                open(config, front = true)
            }
            ACTION_BOOT -> lifecycleScope.launch {
                loading.join()
                if (config.startWithCar) {
                    open(config, front = true)
                } else if (!_state.value.wanted) {
                    stopSelf()
                }
            }
            // Restarted by the system, perhaps after a crash: wait for the user instead of taking the screen again.
            else -> Unit
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running.value = null
        unregisterReceiver(home)
        stopFloating()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        measure()
        scene?.let { show(if (it.grid == frame.grid) it else it.again()) }
    }

    /** The active layout of [new], which Home returns to from now on. Not stored: the caller saves what the user has changed. */
    fun open(new: DeckConfig, front: Boolean = false) {
        config = new
        measure()
        show(DeckScene(this, new).scene(), front)
    }

    /** Opens the deck, or changes what it shows. [front]: other apps may be in front of it now, so it has to come up. */
    fun show(new: Scene, front: Boolean = false) {
        scene = new
        measure()
        _state.value = _state.value.copy(wanted = true)
        if (front) {
            asked = null
            interrupt()
            // Before any app is asked to come, or it would cover it.
            if (panes.hidden) raise = true else engine.showBackdrop()
        }
        arrangeIfNeeded()
        draw()
        check()
    }

    /** The scene that is open, in front again. */
    fun again() {
        scene?.let { show(it, front = true) }
    }

    /** The deck could not come up, and has to leave the page that asked in front. */
    fun stopRaising() {
        raise = false
    }

    /** One app over the centre area: a zoomed card, or any other. Return with [show] and the layout's scene. */
    fun openInCentre(app: String) {
        val now = scene ?: return
        show(centre(app, now))
    }

    private fun centre(app: String, now: Scene): Scene = Scene(
        frame.grid, mapOf(app to frame.grid.whole), strip = now.strip, rail = now.rail, dock = now.dock, missing = now.missing,
        again = { centre(app, now) },
    )

    /** Closes the deck until it is opened again, and gives the screen back to the car's launcher. */
    fun leave() {
        stopFloating()
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        stopSelf()
    }

    private fun stopFloating() {
        arranging?.cancel()
        asked = null
        _arranged.value = null
        leftovers.clear()
        scene = null
        raise = false
        panes.removeAll()
        panes.hidden = true
        engine.release()
        _state.value = State()
    }

    /** The safety rule: decides several times a second whether our windows may be on screen. */
    private fun check() {
        if (scene == null) return
        val missing = Permissions.missing(this).isNotEmpty()
        if (missing) {
            // Their windows went with the accessibility service; all come back when it does.
            interrupt()
            panes.removeAll()
        }
        val screen = DeckAccessibilityService.current()
        val reason = if (missing) HideReason.SCREEN_UNKNOWN else hideReason(
            deck.signals.gear(), deck.signals.camera(), screen, engine.placed.value, engine.arranging.value, ownPage.value,
        )
        if (reason != _state.value.hidden) Log.i(TAG, "hidden: $reason ${screen?.apps?.map { "${it.packageName} ${it.bounds.text()}" }}")
        val was = panes.hidden
        panes.hidden = reason != null
        _state.value = State(true, reason)
        // Whatever was done, windows may have changed since: the apps are asked again when the deck comes back.
        if (reason != null) {
            interrupt()
            asked = null
        }
        // The camera or a phone projection stays in front; the deck comes up when it is over.
        if (raise && !missing && reason !in STAY_AWAY) {
            raise = false
            engine.showBackdrop()
        }
        if (leftovers.toCover(reason, screen?.apps.orEmpty(), engine.placed.value, SystemClock.elapsedRealtime())) engine.showBackdrop()
        if (reason != null) return
        if ((screen?.keyboard != null) != keyboard) {
            keyboard = !keyboard
            draw()
        }
        if (was) {
            arrangeIfNeeded()
            draw()
        }
    }

    /** Stops the steps for the apps where they are. The apps may still come up, late. */
    private fun interrupt() {
        if (arranging?.isActive != true) return
        leftovers.cut(engine.arranging.value, SystemClock.elapsedRealtime())
        arranging?.cancel()
        asked = null
    }

    /** Asks the apps to come to their cells, unless they were already asked just that. */
    private fun arrangeIfNeeded() {
        val now = scene ?: return
        val wanted = now.apps.mapValues { frame.cell(it.value) }
        if (wanted == asked && (now.sheet == null || arranging?.isActive != true)) return
        interrupt()
        asked = null
        _arranged.value = null
        // Under a sheet the windows cannot be seen, so not checked either.
        if (panes.hidden || now.sheet != null) return
        asked = wanted
        arranging = lifecycleScope.launch {
            val reports = engine.arrange(wanted, frame.usable, leftovers.packages.toSet())
            // Given up, but it may still come up.
            val slow = reports.filter { it.outcome == Outcome.TIMED_OUT }.associate { it.app.substringBefore('/') to it.target }
            leftovers.cut(slow, SystemClock.elapsedRealtime())
            _arranged.value = reports
            draw()
        }
    }

    /** Puts a pane on every pixel that is not an app's: while apps are being placed their cells are open, then their real bounds. */
    private fun draw() {
        val now = scene ?: return
        if (Permissions.missing(this).isNotEmpty()) return
        val done = _arranged.value
        val holes = done?.mapNotNull { it.bounds } ?: now.apps.values.map(frame::cell)
        val absent = done.orEmpty().filter { it.outcome != Outcome.PLACED && it.outcome != Outcome.ELSEWHERE }
        val unit = frame.unit
        val bodies = LinkedHashMap<String, PxRect>()
        fun add(id: String, bounds: PxRect, bar: Boolean = false, off: Boolean = false, content: @Composable () -> Unit) {
            // A window was refused, and the deck has closed.
            if (scene == null) return
            bodies[id] = bounds
            panes.show(id, bounds, unit, bar, focusable = id == now.focus, off = off, content = dressed(bounds, content))
        }
        add("strip", frame.strip, frame.cover, content = now.strip)
        add("rail", frame.rail, content = now.rail)
        // Over the car's bars it would also lie over the keyboard. Kept, or the panes would change and a sheet lose its text field.
        add("dock", frame.dock, frame.cover, off = keyboard, content = now.dock)
        now.panes.forEach { (id, cell) -> add(id, frame.cell(cell)) { now.pane(id) } }
        absent.forEach { add("missing ${it.app}", frame.cell(now.apps.getValue(it.app))) { now.missing(it) } }
        val gaps = frame.fillers(holes, bodies.values.toList())
        gaps.forEachIndexed { i, r -> if (scene != null) panes.show("gap $i", r, unit) {} }
        if (scene == null) return
        val names = bodies.keys + gaps.indices.map { "gap $it" }
        panes.retain(if (now.sheet == null) names else names + Scene.SHEET)
        now.sheet?.let {
            panes.showOnTop(Scene.SHEET, frame.centre, unit, focusable = now.focus == Scene.SHEET, content = dressed(frame.centre, it))
        }
    }

    /** In the user's theme, and knowing its place on the screen. */
    private fun dressed(bounds: PxRect, content: @Composable () -> Unit): @Composable () -> Unit {
        val (config, place) = config to PanePlace(bounds, frame.screen)
        return { DeckTheme(config.skin, config.mode.isDark()) { CompositionLocalProvider(LocalPlace provides place, content = content) } }
    }

    private fun measure() {
        val metrics = getSystemService(WindowManager::class.java).maximumWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        bars = Bars(insets.left, insets.top, insets.right, insets.bottom)
        val screen = metrics.bounds.let { PxRect(it.left, it.top, it.right, it.bottom) }
        frame = DeckFrame(screen, bars, coverOverride ?: config.coverBars, config.driverSide)
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, BackdropActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_deck).setContentTitle(getString(R.string.app_name))
            .setContentIntent(open).build()
    }

    companion object {
        private const val TAG = "DeckService"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL = "deck"
        private const val CHECK_MS = 250L
        private const val ACTION_HOME = "com.desaysv.systemui.ACTION_CLICK_HOME_MENU_KEY"
        /** Nothing of ours may come over these, a page neither. */
        val IN_FRONT = setOf(HideReason.REVERSE, HideReason.CAMERA, HideReason.PROJECTION)
        private val STAY_AWAY = IN_FRONT + HideReason.CAR_UNKNOWN
        const val ACTION_SHOW = "show"
        const val ACTION_BOOT = "boot"
        /** Only up and listening. */
        const val ACTION_IDLE = "idle"

        /** Null while the service is not up. */
        val running = MutableStateFlow<DeckService?>(null)
        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state.asStateFlow()

        /** A full-screen page of this app is in front. It is not in the window list the rule reads. */
        val ownPage = MutableStateFlow(false)

        fun start(context: Context, action: String) {
            context.startForegroundService(Intent(context, DeckService::class.java).setAction(action))
        }
    }
}
