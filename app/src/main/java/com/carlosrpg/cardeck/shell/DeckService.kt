package com.carlosrpg.cardeck.shell

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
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
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.isMoving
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
import com.carlosrpg.cardeck.window.LastSeen
import com.carlosrpg.cardeck.window.Leftovers
import com.carlosrpg.cardeck.window.Lost
import com.carlosrpg.cardeck.window.Outcome
import com.carlosrpg.cardeck.window.PaneHost
import com.carlosrpg.cardeck.window.Question
import com.carlosrpg.cardeck.window.ScreenState
import com.carlosrpg.cardeck.window.Strays
import com.carlosrpg.cardeck.window.Tasks
import com.carlosrpg.cardeck.window.Tiles
import com.carlosrpg.cardeck.window.WindowEngine
import com.carlosrpg.cardeck.window.cut
import com.carlosrpg.cardeck.window.cutShort
import com.carlosrpg.cardeck.window.hideReason
import com.carlosrpg.cardeck.window.near
import com.carlosrpg.cardeck.window.text
import com.carlosrpg.cardeck.window.tiles
import com.carlosrpg.cardeck.window.waited
import com.carlosrpg.cardeck.window.withLate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
     * Small panes over an app's window, which is at the given bounds; the last is on top. [AppReport] null: it is still on its way. What
     * covers a window must leave a line of it open, or Android stops telling that it is there ([PxRect.butOneLine]).
     */
    val over: (app: String, bounds: PxRect, report: AppReport?) -> List<Over> = { _, _, _ -> emptyList() },
    /** Over an app that was in its place and is gone: closed by Back, or it has crashed. */
    val gone: @Composable (String) -> Unit = {},
    /** An app on its way to the whole centre, over all that is still there. */
    val opening: @Composable (String) -> Unit = {},
    /** The app whose header has opened its menu, which is the [sheet]. */
    val menu: String? = null,
    /** The [sheet] asks before the layout changes: the dock still names what is behind it. */
    val asks: Boolean = false,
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

/** An [id] that changes puts the pane on top of those that were there before. */
class Over(val id: String, val bounds: PxRect, val touchable: Boolean = true, val content: @Composable () -> Unit)

/** For a pane that hides an app: the line at the bottom keeps the window in Android's list. */
fun PxRect.butOneLine() = copy(bottom = bottom - 1)

/** Owns every window of the deck, from "show" to "leave", and takes them off the screen whenever [hideReason] says so. */
class DeckService : LifecycleService(), SavedStateRegistryOwner {
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    /** [wanted]: the user has the deck open. [hidden]: why it is not on screen all the same. */
    data class State(val wanted: Boolean = false, val hidden: HideReason? = null)

    lateinit var engine: WindowEngine private set
    private lateinit var panes: PaneHost<DeckService>
    val controller get() = deck.controller
    private val config get() = controller.state.value?.config ?: DeckConfig()
    private var scene: Scene? = null

    /**
     * What a sheet or a page lies on, as it was when that opened: the user's changes there show when it closes. Another pane below would be
     * a new window above the sheet, which would then be made again, without its text and its place in a list.
     */
    private var beneath: Scene? = null

    /** Of the scene [base]. Kept while it lies under a sheet, for the same reason. */
    private class Laid(val base: Scene, val tiles: Tiles)
    private var laid: Laid? = null

    /** The scene is the user's deck and follows its state; false: the diagnostics' own. */
    private var following = false
    private var arranging: Job? = null
    private var fitting: Job? = null

    /** Where the apps were last asked to be; null: they have to be asked again. */
    private var asked: Map<String, PxRect>? = null
    private val leftovers = Leftovers()

    /** The backdrop has to come in front of what is there, as soon as the car and the permissions allow. */
    private var raise = false

    /** Nobody asked for [raise]: the process was killed, and the deck comes back by itself. */
    private var unasked = false
    private var keyboard = false

    private val store by lazy { store(this) }
    private var past = Past()
        set(value) {
            if (value == field) return
            val counted = value.returns != field.returns
            field = value
            store.edit().putBoolean("open", value.open).putBoolean("front", value.front)
                .putString("returns", value.returns.joinToString(",")).putInt("start", starts(this))
                .putStringSet("apps", value.apps).putStringSet("whole", value.whole)
                // The next drawing may be what kills the process, and that has to count.
                .run { if (counted) commit() else apply() }
        }

    private val _arranged = MutableStateFlow<List<AppReport>?>(null)
    /** What became of each app of the scene; null: not all are placed yet. */
    val arranged: StateFlow<List<AppReport>?> = _arranged.asStateFlow()

    private val lost = Lost()
    private val strays = Strays()
    private val lastSeen = LastSeen()

    /** An app is being opened over the whole screen: the deck lets it stay there. */
    private var leaving = false
    private var backAt = -BACK_MS
    private var goingBack: Job? = null

    /** The state that [open] drew last, and whether it is changing one now: then it draws it itself, once. */
    private var drawn: DeckState? = null
    private var changing = false

    private val _closing = MutableStateFlow<Set<String>>(emptySet())
    /** Apps that Android was asked to end, until it is known whether it did. */
    val closing: StateFlow<Set<String>> = _closing.asStateFlow()

    private val _cells = MutableStateFlow<Map<String, PxRect>>(emptyMap())
    /** The places of the apps that are still on their way, for what the backdrop says there. */
    val cells: StateFlow<Map<String, PxRect>> = _cells.asStateFlow()

    val appsPlace = AppsPlace()

    private val _clusterLost = MutableStateFlow(false)
    /** Another app has taken the cluster from the deck, and the user has not been on its page since. */
    val clusterLost: StateFlow<Boolean> = _clusterLost.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    /** One line for the driver, for a moment, in the status strip: a toast would be under the panes. */
    val message: StateFlow<String?> = _message.asStateFlow()
    private var talking: Job? = null
    private val saying = Mutex()

    /** Said again after whatever is said over it. */
    private var standing: String? = null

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
            if (instead != null) return instead()
            lifecycleScope.launch {
                controller.ready()
                if (config.answerHome) openAsked(DeckEvent.Home)
            }
        }
    }

    override fun onCreate() {
        savedState.performRestore(null)
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification())
        engine = WindowEngine(this, BackdropActivity::class.java, DeckAccessibilityService::current, Tasks(this, lifecycleScope))
        // The diagnostics have pages of their own.
        panes = PaneHost(this, { if (following) controller.send(DeckEvent.Back) }) { stopFloating() }
        measure()
        if (wasOpen(this)) {
            val returns = store.getString("returns", null).orEmpty().split(',').mapNotNull(String::toLongOrNull)
            fun apps(key: String) = store.getStringSet(key, null).orEmpty().toSet()
            past = Past(true, store.getBoolean("front", false), returns, apps("apps"), apps("whole"))
        }
        registerReceiver(home, IntentFilter(ACTION_HOME))
        deck.signals.start(lifecycleScope)
        lifecycleScope.launch { controller.state.collect {
                if (!following || changing || it === drawn) return@collect
                // A finger in the editor, or a name being typed, changes it many times in a second.
                if (drawn?.let { old -> it?.differsInDraft(old) } != true) open()
            } }
        lifecycleScope.launch {
            // The dock offers the apps that are open outside the layouts until they end.
            combine(controller.state, _state) { deck, s ->
                deck.takeIf { s.wanted && s.hidden == null }?.run { outside - setOfNotNull(centre) }
            }
                .distinctUntilChanged().collectLatest { apps ->
                    while (!apps.isNullOrEmpty()) {
                        delay(GONE_MS)
                        val gone = apps - engine.running().orEmpty().toSet().ifEmpty { continue }
                        if (gone.isNotEmpty()) controller.send(DeckEvent.Ended(gone.toSet()))
                    }
                }
        }
        lifecycleScope.launch {
            // Only while the deck can be seen. What is not known yet right after it comes back must not flash a warning.
            _state.map { it.wanted && it.hidden == null }.distinctUntilChanged().collectLatest { visible ->
                if (visible) deck.car.watch(CarGroup.DRIVE).map(::isMoving).distinctUntilChanged().collectLatest {
                    if (it) delay(FIRST_READ_MS)
                    controller.send(DeckEvent.Moving(it))
                }
            }
        }
        lifecycleScope.launch {
            _state.map { it.wanted && it.hidden == null }.distinctUntilChanged().collectLatest { if (it) deck.gps.listen() }
        }
        lifecycleScope.launch {
            // Hidden for the camera or whatever else: nothing is read aloud and nobody is listened to.
            _state.map { it.wanted && it.hidden == null }.distinctUntilChanged().collectLatest {
                if (it) {
                    delay(LOOK_MS)
                    return@collectLatest deck.messages.look(true)
                }
                deck.messages.look(false)
                deck.messages.quiet()
                deck.voice.stop()
            }
        }
        lifecycleScope.launch {
            _state.map { it.wanted && it.hidden == null }.distinctUntilChanged().collectLatest { if (it) deck.updater.watch() }
        }
        lifecycleScope.launch {
            _state.map { it.wanted && it.hidden == null }.distinctUntilChanged().collectLatest { visible ->
                if (visible) deck.updater.offerOnDeck { version ->
                    // The diagnostics, or somebody who is typing.
                    if (following && !keyboard) controller.send(DeckEvent.OfferUpdate(version))
                    controller.state.value?.sheet is Sheet.Update
                }
            }
        }
        lifecycleScope.launch {
            // The cluster is made at its first use, which is not to be in onCreate.
            controller.ready()
            deck.cluster.state.map { it.isLost }.distinctUntilChanged().collectLatest { lost ->
                _clusterLost.value = lost && controller.state.value?.page != Page.CLUSTER
                if (!_clusterLost.value) return@collectLatest
                _state.first { it.wanted && it.hidden == null }
                val by = deck.cluster.state.value.by
                say(if (by == null) getString(R.string.cluster_lost_some) else getString(R.string.cluster_lost, nameOf(by)))
                controller.state.first { it?.page == Page.CLUSTER }
                _clusterLost.value = false
            }
        }
        lifecycleScope.launch {
            if (!deck.updater.isFresh()) return@launch
            _state.first { it.wanted && it.hidden == null }
            // Android's own page may be closing still.
            delay(LOOK_MS)
            say(getString(R.string.update_done, BuildConfig.VERSION_NAME), keep = true)
            deck.updater.told()
        }
        lifecycleScope.launch {
            while (true) {
                val before = Permissions.missing()
                withContext(Dispatchers.IO) { Permissions.ask(this@DeckService) }
                if (Permissions.missing() != before) check()
                delay(PERMISSIONS_MS)
            }
        }
        lifecycleScope.launch {
            while (true) {
                check()
                // Also on every change of the window list, so that the deck leaves at once.
                val seen = DeckAccessibilityService.screen.value
                withTimeoutOrNull(CHECK_MS) { DeckAccessibilityService.screen.first { it !== seen } }
            }
        }
        lifecycleScope.launch {
            // After a kill the one try of the start may not be enough. The backdrop also tries, but it stays behind without the service.
            while (true) {
                delay(ENABLE_MS)
                if (scene != null) DeckAccessibilityService.enable(this@DeckService)
            }
        }
        lifecycleScope.launch {
            controller.ready()
            // The file is whole again by the next start: until the driver has been told, this remembers it.
            controller.damage?.let { store.edit().putBoolean(if (it.lost) "lost" else "part", true).apply() }
            controller.damage = null
            val text = when {
                store.getBoolean("lost", false) -> R.string.config_lost
                store.getBoolean("part", false) -> R.string.config_part
                else -> return@launch
            }
            _state.first { it.wanted && it.hidden == null }
            standing = getString(text)
            if (!saying.isLocked) _message.value = standing
            // Only the time that it can be seen.
            var left = LOST_CONFIG_MS
            while (left > 0) {
                delay(CHECK_MS)
                if (_state.value.run { wanted && hidden == null }) left -= CHECK_MS
            }
            if (_message.value == standing) _message.value = null
            standing = null
            store.edit().remove("lost").remove("part").apply()
        }
        lifecycleScope.launch {
            // Once, until a save works again.
            controller.unsaved.collect { if (it) say(getString(R.string.config_not_saved), keep = true) }
        }
        lifecycleScope.launch { deck.titleBar.state.drop(1).collect { fitTitleBar() } }
        // At once when the gear or the camera changes, too.
        lifecycleScope.launch { deck.signals.raw.collect { check() } }
        running.value = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_SHOW -> lifecycleScope.launch {
                controller.ready()
                openAsked()
            }
            ACTION_BOOT -> lifecycleScope.launch {
                controller.ready()
                if (config.enabled && config.startWithCar) {
                    openAsked()
                } else if (!_state.value.wanted) {
                    past = Past()
                    stopSelf()
                }
            }
            // As it was before: a deck that the user had closed stays closed, whatever is set for the start of the car.
            ACTION_UPDATED -> lifecycleScope.launch {
                controller.ready()
                if (past.open) openAsked() else if (!_state.value.wanted) stopSelf()
            }
            // The process was killed. The system starts the service again with no intent, or the backdrop comes first: whichever it is.
            // Or the diagnostics page is what Android restores.
            ACTION_RETURN, ACTION_IDLE, null -> lifecycleScope.launch {
                controller.ready()
                comeBack()
            }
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
        val now = scene ?: return
        val turned = now.grid != frame.grid
        // Android has moved the apps with the screen. Out of their cells they look like other apps, and the deck may have hidden for them.
        val front = turned && (!panes.hidden || strays.alone)
        if (following) open(front) else show(if (turned) now.again() else now, front)
    }

    /** By the user, or because the car has started: whatever happened before no longer counts. */
    private fun openAsked(event: DeckEvent? = null) {
        past = past.copy(returns = emptyList())
        unasked = false
        open(front = true, event)
    }

    /** What stays away from the camera, a projection and an unknown car is [check], as whenever the deck comes up. */
    private fun comeBack() {
        if (scene != null) return
        val (what, next) = past.comeBack(SystemClock.elapsedRealtime())
        Log.i(TAG, "after a kill: $what")
        past = next
        if (what == ComeBack.NO) return
        unasked = what == ComeBack.FRONT
        open(front = unasked)
    }

    /** The user's deck, as [controller] has it after [event]. [front]: other apps may be in front of it now, so it has to come up. */
    fun open(front: Boolean = false, event: DeckEvent? = null) {
        // What the diagnostics had there is not what the user's pages lie on.
        if (!following) scene = null
        following = true
        event?.let(::change)
        measure()
        if (controller.state.value?.grid != frame.grid) change(DeckEvent.Turned(frame.grid))
        val state = controller.state.value ?: return
        drawn = state
        display(DeckScene(this, state).scene(), front)
    }

    private fun change(event: DeckEvent) {
        changing = true
        controller.send(event)
        changing = false
    }

    /** A scene of the diagnostics, in place of the user's deck until the next [open]. */
    fun show(new: Scene, front: Boolean = false) {
        following = false
        display(new, front)
    }

    private fun display(new: Scene, front: Boolean) {
        val under = beneath ?: scene?.takeIf { it.sheet == null }
        scene = new
        beneath = if (new.sheet == null || !following) null else under?.takeIf { it.grid == new.grid } ?: new.also {
            // Its cells are others, and nothing has been put in them.
            interrupt()
            asked = null
            _arranged.value = null
            lost.clear()
        }
        measure()
        _state.value = _state.value.copy(wanted = true)
        DeckAccessibilityService.wanted = true
        if (following) past = past.copy(open = true, front = past.front || front)
        past = past.copy(apps = past.apps + new.apps.keys.map { it.substringBefore('/') })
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
        scene?.let { display(it, front = true) }
    }

    /** The deck could not come up, and has to leave the page that asked in front. */
    fun stopRaising() {
        raise = false
    }

    /** Asks the apps again to come to their places. */
    fun retry() {
        interrupt()
        asked = null
        arrangeIfNeeded()
        draw()
    }

    /** As Android's own Back would: the topmost thing of the deck, or else the app in use. */
    fun goBack() {
        if (controller.send(DeckEvent.Back)) back()
    }

    /** For the app in use. An app over the centre that is not there has nothing to go back to: the layout returns. */
    fun back() {
        val state = controller.state.value ?: return
        val whole = state.spots.singleOrNull()?.takeIf { state.centre != null || state.zoom != null }
        val absent = _arranged.value.orEmpty().any { it.app == whole?.app && it.bounds == null } ||
            whole?.app?.let(lost::isMissing) == true
        if (whole != null && (absent || whole.app == null || whole.app in state.closed)) {
            controller.send(DeckEvent.LeaveCentre)
            return
        }
        // One that waits is this one.
        if (goingBack?.isActive == true) return
        goingBack = lifecycleScope.launch {
            // A sheet that has just closed may have the focus still, and would take the key and drop it.
            withTimeoutOrNull(FOCUS_WAIT_MS) {
                while (true) delay(panes.focusReturnsIn().takeIf { it > 0 } ?: break)
            } ?: return@launch
            // Never to the camera, another app, or something of the deck that came up meanwhile.
            if (_state.value.hidden != null || controller.state.value?.covered != false) return@launch
            backAt = SystemClock.elapsedRealtime()
            DeckAccessibilityService.running.value?.back()
        }
    }

    /**
     * Over the whole screen. The deck hides, and shows its layout when it returns. When the app cannot be opened [orElse] is tried, and
     * then the driver is told, by its [name].
     */
    fun openFullScreen(app: String, orElse: Intent? = null, name: String = nameOf(app)) {
        lifecycleScope.launch {
            // Until it is over nothing of the layout is placed, or its apps would come up over this one.
            leaving = true
            try {
                // Whatever was being placed must not come up over it, nor the backdrop.
                val placing = arranging
                interrupt()
                placing?.join()
                asked = null
                if (engine.openFullScreen(app) != null && !startElse(orElse)) {
                    return@launch say(getString(R.string.cannot_open, name))
                }
                leftovers.clear()
                past = past.copy(apps = past.apps + app, whole = past.whole + app)
                withTimeoutOrNull(FULL_SCREEN_MS) { _state.first { it.hidden != null } }
                controller.send(DeckEvent.Home)
            } finally {
                leaving = false
                retry()
            }
        }
    }

    private fun startElse(intent: Intent?): Boolean = try {
        intent?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } != null
    } catch (_: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "$intent", e)
        false
    }

    /** Takes [apps] off the screen and ends them, as far as Android lets an ordinary app do it. */
    fun close(apps: Set<String>) {
        lifecycleScope.launch {
            _closing.value += apps
            controller.send(DeckEvent.Closed(apps))
            // Only an app that cannot be seen can be ended. The others of the layout come back when the page closes.
            engine.showBackdrop()
            asked = null
            delay(COVERED_MS)
            apps.forEach(deck.apps::kill)
            // Whether Android ended them is only seen a moment later.
            delay(ENDED_MS)
            // One that was opened again by now is where the user wants it.
            val closed = controller.state.value?.closed.orEmpty() intersect apps
            val still = openApps().filter { it in closed }
            if (still.isNotEmpty()) {
                say(still.singleOrNull()?.let { getString(R.string.open_still_one, nameOf(it)) } ?: getString(R.string.open_still))
            }
            _closing.value -= apps
        }
    }

    /** The apps that are open, as far as the deck may know: without the recommended permissions, only its own. */
    suspend fun openApps(): List<String> {
        val state = controller.state.value ?: return emptyList()
        return (engine.running() ?: (engine.placed.value.keys - state.closed).toList()).filter { it in state.installed }
    }

    /** The next line takes the place of the last one at once, unless that one has to be read ([keep]): then it waits. */
    fun say(text: String, keep: Boolean = false) {
        talking?.cancel()
        val job = lifecycleScope.launch {
            saying.withLock {
                _message.value = text
                delay(messageMs(text))
                _message.value = standing
            }
        }
        if (!keep) talking = job
    }

    /** Runs a control of the car, and tells the driver why it did not go through. */
    fun tell(control: suspend () -> Verdict) {
        lifecycleScope.launch {
            when (val verdict = control()) {
                is Verdict.Allowed -> verdict.hint?.let { say(getString(it.text)) }
                Verdict.Confirm -> say(getString(R.string.confirm_off))
                is Verdict.Refused -> say(getString(verdict.reason.text))
            }
        }
    }

    fun nameOf(app: String) = deck.apps.run { find(app)?.name ?: if (installed.value.isEmpty()) getString(R.string.app_some) else app }

    /** Closes the deck until it is opened again, and gives the screen back to the car's launcher. */
    fun leave() {
        // Without the deck nobody would give the cluster back.
        deck.cluster.leave()
        past = Past()
        stopFloating()
        controller.send(DeckEvent.Home)
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        stopSelf()
    }

    /** Closes the deck for good: only the user's tap on [BackdropActivity] brings it back. */
    fun disable() {
        leave()
        controller.send(DeckEvent.Configure { it.copy(enabled = false) })
    }

    private fun stopFloating() {
        arranging?.cancel()
        fitting?.cancel()
        asked = null
        _arranged.value = null
        leftovers.clear()
        lost.clear()
        strays.forget()
        scene = null
        beneath = null
        laid = null
        following = false
        raise = false
        unasked = false
        panes.removeAll()
        panes.hidden = true
        engine.release()
        _state.value = State()
        DeckAccessibilityService.wanted = false
        controller.send(DeckEvent.PanesGone)
    }

    /** The safety rule: decides several times a second whether our windows may be on screen. */
    private fun check() {
        if (scene == null) return
        // Telling that the deck is hidden ends the opening, and this look is still about it.
        val onPurpose = leaving
        val missing = Permissions.missing().isNotEmpty()
        val now = SystemClock.elapsedRealtime()
        if (missing) {
            // Their windows went with the accessibility service; all come back when it does.
            interrupt()
            panes.removeAll()
            controller.send(DeckEvent.PanesGone)
        }
        val screen = DeckAccessibilityService.current()
        val waited = _arranged.value.orEmpty().waited()
        val late = _arranged.value?.withLate(screen?.apps.orEmpty(), engine.others)
        if (late != null) {
            (waited.keys - late.waited().keys).forEach {
                Log.i(TAG, "late: $it")
                engine.adopt(it, waited.getValue(it))
                past = past.copy(whole = past.whole - it)
            }
            _arranged.value = late
        }
        // It only keeps the deck where it is: one that is hidden waits until the screen is known.
        val known = lastSeen.look(screen, !missing && !panes.hidden && engine.isMoving(now), now)
        // Also those of steps that were cut short, which the engine does not know in their places.
        val cells = (beneath ?: scene)?.apps.orEmpty().entries.associate { (app, cell) -> app.substringBefore('/') to frame.window(cell) }
        val reason = if (missing) HideReason.SCREEN_UNKNOWN else hideReason(
            deck.signals.gear(), deck.signals.camera(), known,
            known?.apps.orEmpty().cutShort(cells, past.whole, frame.usable) + waited + engine.placed.value,
            engine.arranging.value,
            ownPage.value || question.isInFront(screen?.apps.orEmpty(), now),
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
        val apps = screen?.apps.orEmpty()
        // The camera or a phone projection stays in front; the deck comes up when it is over.
        if (raise && !missing && reason !in STAY_AWAY) {
            val may = when {
                !unasked -> true
                reason == HideReason.OWN_PAGE -> false
                else -> screen?.let { mayCover(apps, frame.usable, launcher, past, config.appCards.flatMap { it.apps }.toSet()) }
            }
            if (may != null) {
                raise = false
                unasked = false
            }
            if (may == true) engine.showBackdrop()
        }
        // Both have to see every look, so neither may be skipped.
        val leftover = leftovers.toCover(reason, apps, engine.placed.value, now)
        val stray = strays.toReturn(reason, apps, cells + engine.placed.value, now)
        if (onPurpose) strays.forget()
        if (following) past = past.seen(reason, strays.alone, raise)
        if (leftover || stray && !onPurpose) engine.showBackdrop()
        if (reason != null || screen == null) return
        if ((screen.keyboard != null) != keyboard) {
            keyboard = !keyboard
            draw()
        }
        if (was) arrangeIfNeeded()
        if (was || late != null) draw()
        if (late != null) fitLater()
        lookForApps(screen)
    }

    /**
     * Notices an app that has left its place. It may also be under a window of the car, a call for example, so what is drawn there leaves
     * a line open and goes as soon as the app is seen again.
     */
    private fun lookForApps(screen: ScreenState) {
        val now = scene ?: return
        if (now.sheet != null || arranging?.isActive == true || screen.keyboard != null) return
        val places = _arranged.value.orEmpty().mapNotNull { r -> r.bounds?.let { r.app to it } }.toMap()
        val time = SystemClock.elapsedRealtime()
        val back = time - backAt < BACK_MS
        if (!lost.look(places, screen.apps, engine.others, time, back)) return
        val state = controller.state.value
        val left = state?.centre ?: state?.spots?.singleOrNull()?.app?.takeIf { state.zoom != null }
        if (following && left in lost.apps && back) {
            controller.send(DeckEvent.LeaveCentre)
        } else {
            draw()
        }
    }

    /** Stops the steps for the apps where they are. The apps may still come up, late. */
    private fun interrupt() {
        fitting?.cancel()
        if (arranging?.isActive != true) return
        leftovers.cut(engine.arranging.value, SystemClock.elapsedRealtime())
        arranging?.cancel()
        asked = null
    }

    /** Asks the apps to come to their cells, unless they were already asked just that. */
    private fun arrangeIfNeeded() {
        val now = scene ?: return
        // Until it closes nothing moves, and what is known of the apps stays as true as it was.
        if (beneath != null) {
            if (arranging?.isActive == true) interrupt()
            return
        }
        val wanted = now.apps.mapValues { frame.window(it.value) }
        if (wanted == asked && (now.sheet == null || arranging?.isActive != true)) return
        interrupt()
        asked = null
        _arranged.value = null
        lost.clear()
        // Under a sheet the windows cannot be seen, so not checked either.
        if (panes.hidden || now.sheet != null || leaving) return
        asked = wanted
        val first = wanted.values.firstOrNull()
        if (first != null && deck.titleBar.mayMeasure()) {
            arranging = lifecycleScope.launch {
                val height = engine.titleBar(first)
                asked = null
                arranging = null
                // The apps come after it, each already in its right place.
                deck.titleBar.measured(height)
                fitTitleBar()
            }
            return
        }
        arranging = lifecycleScope.launch {
            val reports = engine.arrange(wanted, frame.usable, leftovers.packages.toSet())
            // Given up, but it may still come up.
            leftovers.cut(reports.waited(), SystemClock.elapsedRealtime())
            _arranged.value = reports
            val (there, absent) = reports.partition { it.bounds != null }
            fun List<AppReport>.packages() = map { it.app.substringBefore('/') }.toSet()
            // Not those that nobody has opened, or that are on the cluster.
            val opened = absent.filter { it.outcome != Outcome.NOT_INSTALLED && it.outcome != Outcome.ON_CLUSTER }
            past = past.copy(whole = past.whole - there.packages() + opened.packages())
            draw()
            fitLater()
        }
    }

    private fun fitLater() {
        fitting?.cancel()
        fitting = lifecycleScope.launch {
            for (wait in FIT_MS) {
                delay(wait)
                if (scene?.sheet == null && !keyboard) engine.refitStarted()
            }
        }
    }

    /** What the title bar of the apps is known to be has changed: they move at once, or when the deck is back. */
    private fun fitTitleBar() {
        measure()
        arrangeIfNeeded()
        draw()
    }

    /** Puts a pane on every pixel that is not an app's: while apps are being placed their cells are open, then their real bounds. */
    private fun draw() {
        val now = scene ?: return
        if (Permissions.missing().isNotEmpty()) return
        val base = beneath ?: now
        val done = _arranged.value
        val holes = done?.mapNotNull { it.bounds } ?: base.apps.values.map(frame::window)
        val absent = done.orEmpty().filter { it.outcome != Outcome.PLACED && it.outcome != Outcome.ELSEWHERE }
        val unit = frame.unit
        val bodies = LinkedHashMap<String, PxRect>()
        fun add(
            id: String, bounds: PxRect, bar: Boolean = false, off: Boolean = false, focusable: Boolean = false,
            content: @Composable () -> Unit,
        ) {
            // A window was refused, and the deck has closed.
            if (scene == null) return
            bodies[id] = bounds
            panes.show(id, bounds, unit, bar, focusable, off, content = dressed(bounds, content))
        }
        add("strip", frame.strip, frame.cover, content = now.strip)
        add("rail", frame.rail, content = now.rail)
        // Over the car's bars it would also lie over the keyboard. Kept, or the panes would change and a sheet lose its text field.
        add("dock", frame.dock, frame.cover, off = keyboard, content = if (now.asks) base.dock else now.dock)
        _cells.value = base.apps.filterKeys { app -> done?.none { it.app == app } != false }.mapValues { frame.cell(it.value) }
        val above = base.apps.flatMap { (app, cell) ->
            val report = done?.find { it.app == app }
            val bounds = report?.bounds ?: frame.window(cell)
            val closed = if (app in lost.apps) listOf(Over("gone $app", bounds.butOneLine()) { base.gone(app) }) else emptyList()
            // A new name, to be above what has just come.
            val others = base.over(app, bounds, report)
            closed + if (closed.isEmpty()) others else others.map { Over("${it.id} gone", it.bounds, it.touchable, it.content) }
        }
        // A header is partly above its window: that place is its own, and no area or gap may lie over it.
        val taken = holes + above.filter { it.touchable }.map { it.bounds }
        val tiles = laid?.takeIf { beneath != null && it.base === base }?.tiles ?: frame.centre.tiles(
            base.panes.mapValues { frame.cell(it.value) }, taken + absent.map { frame.cell(base.apps.getValue(it.app)) },
        ).also { laid = Laid(base, it) }
        // Cut, because under a page the user can move or show the rail. With the wallpaper, also where there is no card: Android draws a
        // shadow around an app's window, a grey edge on the light skins.
        tiles.areas.forEachIndexed { i, area ->
            add("area $i", area.bounds.cut(frame.centre), focusable = now.focus in area.cards) { AreaCards(area.cards) { base.pane(it) } }
        }
        absent.forEach {
            val cell = frame.cell(base.apps.getValue(it.app))
            // It may still come up there, and has to be seen when it does.
            add("missing ${it.app}", if (it.outcome == Outcome.TIMED_OUT) cell.butOneLine() else cell) { base.missing(it) }
        }
        // One app over the whole centre: a single card until it is there, or the layout would go away piece by piece. As above, the app has
        // to be seen when it comes.
        base.apps.entries.singleOrNull()?.takeIf { (app, cell) ->
            done == null && base.panes.isEmpty() && engine.placed.value[app.substringBefore('/')]?.near(frame.window(cell)) != true
        }?.let { (app, cell) -> add("opening $app", frame.cell(cell).butOneLine()) { base.opening(app) } }
        frame.edges(if (beneath == null) taken else emptyList()).forEachIndexed { i, r -> add("edge $i", r) { OnWallpaper {} } }
        tiles.gaps.forEachIndexed { i, r -> add("gap $i", r.cut(frame.centre)) { OnWallpaper {} } }
        if (scene == null) return
        val over = above.filter { beneath == null || frame.staysUnderSheet(it.bounds) }
        panes.raise(over.associate { it.id to it.bounds }, bodies.keys)
        over.forEach {
            // The menu's own window takes no touch until it is first drawn, and the app below would get it: the header, which is there
            // already, takes them from now on. shortcut: not at its left, where the menu of a very narrow card may begin.
            val opened = now.menu != null && it.id.startsWith("header ${now.menu}")
            val reach = if (opened) it.bounds.copy(right = frame.centre.right, bottom = frame.centre.bottom) else null
            if (scene != null) {
                panes.show(it.id, it.bounds, unit, touchable = it.touchable, reach = reach, content = dressed(it.bounds, it.content))
            }
        }
        if (scene == null) return
        val names = bodies.keys + over.map { it.id }
        // Before what is under it goes.
        now.sheet?.let {
            panes.showOnTop(Scene.SHEET, frame.centre, unit, focusable = now.focus == Scene.SHEET, content = dressed(frame.centre, it))
        }
        panes.retain(if (now.sheet == null) names else names + Scene.SHEET)
    }

    /** In the user's theme, and knowing its place on the screen. */
    private fun dressed(bounds: PxRect, content: @Composable () -> Unit): @Composable () -> Unit {
        val (config, place) = config to PanePlace(bounds, frame.screen)
        return { DeckTheme(config.skin, config.mode.isDark()) { Placed(place, config.driverSide, content) } }
    }

    private fun measure() {
        val metrics = getSystemService(WindowManager::class.java).maximumWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        bars = Bars(insets.left, insets.top, insets.right, insets.bottom)
        val screen = metrics.bounds.let { PxRect(it.left, it.top, it.right, it.bottom) }
        val cover = coverOverride ?: config.coverBars
        frame = DeckFrame(screen, bars, cover, config.driverSide, config.showRail || !following, deck.titleBar.height)
    }

    private val launcher by lazy {
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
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
        private const val PERMISSIONS_MS = 1_000L
        /** Longer than the system takes to bind the service itself, which another try would cut off. */
        private const val ENABLE_MS = 5_000L
        /** How long a Back may wait for the focus of the app. */
        private const val FOCUS_WAIT_MS = 1_000L
        /** After Back, how long an app may take to close. */
        private const val BACK_MS = 5_000L
        /** When an app that was started may have its real screen, one after the other. */
        private val FIT_MS = listOf(3_000L, 7_000L)
        /** Until then nobody has read what is on a page that comes back. */
        private const val LOOK_MS = 1_500L
        private const val FIRST_READ_MS = 1_500L
        private const val FULL_SCREEN_MS = 5_000L
        private const val COVERED_MS = 1_000L
        private const val ENDED_MS = 2_500L
        private const val GONE_MS = 30_000L
        /** Said right after the start, when the driver may not be looking yet. */
        private const val LOST_CONFIG_MS = 15_000L
        private const val ACTION_HOME = "com.desaysv.systemui.ACTION_CLICK_HOME_MENU_KEY"
        /** Nothing of ours may come over these, a page neither. */
        val IN_FRONT = setOf(HideReason.REVERSE, HideReason.CAMERA, HideReason.PROJECTION)
        private val STAY_AWAY = IN_FRONT + HideReason.CAR_UNKNOWN
        const val ACTION_SHOW = "show"
        const val ACTION_BOOT = "boot"
        /** After an update of the app. */
        const val ACTION_UPDATED = "updated"
        /** After the process was killed: open again if it was open. */
        const val ACTION_RETURN = "return"
        /** Up and listening, for the diagnostics; after a kill as [ACTION_RETURN]. */
        const val ACTION_IDLE = "idle"

        /** Nothing but the start itself: Android 11 gives a service the microphone only when it was started with a window showing. */
        const val ACTION_MICROPHONE = "microphone"

        /** Null while the service is not up. */
        val running = MutableStateFlow<DeckService?>(null)
        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state.asStateFlow()

        /** A full-screen page of this app is in front. It is not in the window list the rule reads. */
        val ownPage = MutableStateFlow(false)

        /** Android's, about an update of the deck. */
        val question = Question()

        private fun store(context: Context) = context.getSharedPreferences("past", MODE_PRIVATE)
        /** It cannot change while this process runs. */
        private var starts: Int? = null
        private fun starts(context: Context) =
            starts ?: Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0).also { starts = it }

        /** The deck was open, and since the car started: what happens at a start is [ACTION_BOOT]'s to say. */
        private fun wasOpen(context: Context) =
            store(context).run { getBoolean("open", false) && getInt("start", -1) == starts(context) }

        /** Android does not start the service again after a kill when another app was in front. */
        fun startAgain(context: Context) {
            if (running.value == null && wasOpen(context)) start(context, ACTION_RETURN)
        }

        fun start(context: Context, action: String) {
            context.startForegroundService(Intent(context, DeckService::class.java).setAction(action))
        }
    }
}
