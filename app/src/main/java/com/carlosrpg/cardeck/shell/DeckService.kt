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
import android.provider.Settings
import android.util.Log
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Composable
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
import com.carlosrpg.cardeck.window.AppReport
import com.carlosrpg.cardeck.window.Bars
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.DeckFrame
import com.carlosrpg.cardeck.window.HideReason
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
    val apps: Map<String, CellRect> = emptyMap(),
    val panes: Map<String, CellRect> = emptyMap(),
    /** The pane with a text field, while it is in use. */
    val focus: String? = null,
    val strip: @Composable () -> Unit,
    val rail: @Composable () -> Unit,
    val dock: @Composable () -> Unit,
    val pane: @Composable (String) -> Unit = {},
    val missing: @Composable (AppReport) -> Unit,
)

/** Owns every window of the deck, from "show" to "leave", and takes them off the screen whenever [hideReason] says so. */
class DeckService : LifecycleService(), SavedStateRegistryOwner {
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    /** [wanted]: the user has the deck open. [hidden]: why it is not on screen all the same. */
    data class State(val wanted: Boolean = false, val hidden: HideReason? = null)

    /** The outcome of the last scene shown. */
    class Arranged(val scene: Scene, val reports: List<AppReport>)

    lateinit var engine: WindowEngine private set
    private lateinit var panes: PaneHost<DeckService>
    private var config = DeckConfig()
    private var scene: Scene? = null
    private var arranging: Job? = null

    /** A step for an app was cut short: it may be full screen, and only the backdrop can take it away. */
    private var interrupted = false

    /** The backdrop has to come in front of what is there, as soon as the car and the permissions allow. */
    private var raise = false
    private var keyboard = false

    private val _arranged = MutableStateFlow<Arranged?>(null)
    val arranged: StateFlow<Arranged?> = _arranged.asStateFlow()

    /** Replaces the setting for the diagnostics; null: the setting. */
    var coverOverride: Boolean? = null

    lateinit var frame: DeckFrame private set
    var bars = Bars()
        private set

    /** The car's Home button starts its own launcher, then sends this. */
    private val home = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (config.answerHome) show(DeckScene(this@DeckService, config).scene(), front = true)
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
        lifecycleScope.launch { config = deck.config.await() }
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
                config = deck.config.await()
                show(DeckScene(this@DeckService, config).scene(), front = true)
            }
            ACTION_BOOT -> lifecycleScope.launch {
                config = deck.config.await()
                if (config.startWithCar) {
                    show(DeckScene(this@DeckService, config).scene(), front = true)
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
        scene?.let { show(it) }
    }

    /** Opens the deck, or changes what it shows. [front]: other apps may be in front of it now, so it has to come up. */
    fun show(new: Scene, front: Boolean = false) {
        scene = new
        measure()
        if (front) raise = true
        _arranged.value = null
        _state.value = _state.value.copy(wanted = true)
        arranging?.cancel()
        if (!panes.hidden) arrange() else draw()
        check()
    }

    /** One app over the centre area: a zoomed card, or any other. Return with [show] and the layout's scene. */
    fun openInCentre(app: String) {
        val now = scene ?: return
        show(Scene(mapOf(app to frame.grid.whole), strip = now.strip, rail = now.rail, dock = now.dock, missing = now.missing))
    }

    /** Closes the deck until it is opened again, and gives the screen back to the car's launcher. */
    fun leave() {
        stopFloating()
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        stopSelf()
    }

    private fun stopFloating() {
        arranging?.cancel()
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
            arranging?.cancel()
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
        if (reason != null && arranging?.isActive == true) {
            arranging?.cancel()
            interrupted = true
        }
        // The camera or a phone projection stays in front; the deck comes up when it is over.
        if (raise && !missing && reason !in STAY_AWAY) {
            raise = false
            engine.showBackdrop()
        }
        if (reason == HideReason.OTHER_APP && interrupted) {
            interrupted = false
            // Whatever the cut left on screen; not over an app the user has opened.
            if (screen?.apps.orEmpty().all { it.packageName in scene!!.apps }) engine.showBackdrop()
        }
        if (reason != null) return
        if ((screen?.keyboard != null) != keyboard) {
            keyboard = !keyboard
            draw()
        }
        if (was) {
            interrupted = false
            arrange()
        }
    }

    private fun arrange() {
        val now = scene ?: return
        arranging?.cancel()
        _arranged.value = null
        arranging = lifecycleScope.launch {
            val reports = engine.arrange(now.apps.mapValues { frame.cell(it.value) }, frame.usable)
            _arranged.value = Arranged(now, reports)
            draw()
        }
        draw()
    }

    /** Puts a pane on every pixel that is not an app's: while apps are being placed their cells are open, then their real bounds. */
    private fun draw() {
        val now = scene ?: return
        if (Permissions.missing(this).isNotEmpty()) return
        val done = _arranged.value?.takeIf { it.scene === now }
        val holes = done?.reports?.mapNotNull { it.bounds } ?: now.apps.values.map(frame::cell)
        val absent = done?.reports.orEmpty().filter { it.outcome != Outcome.PLACED && it.outcome != Outcome.ELSEWHERE }
        val unit = frame.unit
        val bodies = LinkedHashMap<String, PxRect>()
        fun add(id: String, bounds: PxRect, bar: Boolean = false, content: @Composable () -> Unit) {
            bodies[id] = bounds
            panes.show(id, bounds, unit, bar, focusable = id == now.focus, content = content)
        }
        add("strip", frame.strip, frame.cover, now.strip)
        add("rail", frame.rail, content = now.rail)
        // Over the car's bars it would also lie over the keyboard.
        if (!keyboard) add("dock", frame.dock, frame.cover, now.dock)
        now.panes.forEach { (id, cell) -> add(id, frame.cell(cell)) { now.pane(id) } }
        absent.forEach { add("missing ${it.app}", frame.cell(now.apps.getValue(it.app))) { now.missing(it) } }
        val gaps = frame.fillers(holes, bodies.values.toList())
        gaps.forEachIndexed { i, r -> panes.show("gap $i", r, unit) {} }
        panes.retain(bodies.keys + gaps.indices.map { "gap $it" })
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
        private val STAY_AWAY = setOf(HideReason.REVERSE, HideReason.CAMERA, HideReason.CAR_UNKNOWN, HideReason.PROJECTION)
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
