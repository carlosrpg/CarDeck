package com.carlosrpg.cardeck.cluster

import android.Manifest
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import app.jconfig.carbus.cluster.ClusterNavigation
import com.carlosrpg.cardeck.model.ClusterLayout
import com.carlosrpg.cardeck.model.ClusterView
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the car is asked: to switch the cluster to its navigation view, and back. False: it did not go out. */
interface ClusterSignals {
    val connected: Boolean
    fun toCluster(): Boolean
    fun toCar(): Boolean
}

/** Make it on the main thread, where the vendor's client must be bound. Binding asks the car nothing. */
class CarCluster(context: Context) : ClusterSignals {
    private val area = ClusterNavigation.create(context).also { it.bind() }
    override val connected get() = area.connected
    override fun toCluster() = area.toCluster()
    override fun toCar() = area.toCenter()
}

/** The emulator has no such view: whatever is on the second display shows. */
object SimulatedCluster : ClusterSignals {
    override val connected = true
    override fun toCluster() = true
    override fun toCar() = true
}

/**
 * Puts on the instrument cluster what the driver taps, and gives it back. The cluster is a second Android display that shows inside the
 * car's own panel, but only in its navigation view, which has to be asked for. Every decision is in [on]; this carries them out, one at a
 * time. The requests, their order and the way a window is started are those of QuickSettings, which were seen to work on the car;
 * only [ClusterStep.AskAgain], both requests in a row, was not.
 * [signals] is null when the vendor's bus could not be started.
 */
class ClusterControl(
    private val context: Context, private val scope: CoroutineScope, private val signals: ClusterSignals?, private val feeds: ClusterFeeds,
) {
    private val _state = MutableStateFlow(ClusterState())
    val state: StateFlow<ClusterState> = _state.asStateFlow()

    private val displays = context.getSystemService(DisplayManager::class.java)
    private val overlay = ClusterOverlay(context, feeds, state)
    private val events = Channel<ClusterEvent>(Channel.UNLIMITED)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val store = context.getSharedPreferences("cluster", Context.MODE_PRIVATE)
    private var asking: Deferred<Boolean>? = null

    /** How long the last report of the windows took, for the diagnostics: the system's window manager waits meanwhile. */
    @Volatile var readMs: Long? = null
        private set
    private var reading: Deferred<List<ClusterWindow>?>? = null

    /** Once, on the main thread. It asks the car for something only if the process was killed with something on the cluster. */
    fun start() {
        recover()
        scope.launch { for (event in events) handle(event) }
        scope.launch {
            state.map { it.phase }.distinctUntilChanged().collectLatest { phase ->
                while (phase != Phase.CAR) {
                    if (phase == Phase.LEAVING) {
                        delay(ON_MS)
                        events.trySend(ClusterEvent.Retry(look()))
                    } else {
                        events.trySend(ClusterEvent.Looked(look()))
                        withTimeoutOrNull(if (phase == Phase.ON || phase == Phase.YIELDED) ON_MS else BUSY_MS) { wake.receive() }
                    }
                }
            }
        }
        scope.launch { feeds.config.map { it?.clusterWidgets }.distinctUntilChanged().collect { events.trySend(ClusterEvent.Redraw) } }
        displays.registerDisplayListener(
            object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = Unit
                override fun onDisplayChanged(displayId: Int) = Unit
                override fun onDisplayRemoved(displayId: Int) {
                    wake.trySend(Unit)
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    /** The widgets while they are being moved; null: as they are saved. */
    fun preview(layout: ClusterLayout?) {
        feeds.draft.value = layout
    }

    /** Only from a tap. */
    fun show(view: ClusterView) {
        events.trySend(ClusterEvent.Tap(view, SystemClock.elapsedRealtime()))
    }

    /** The deck closes: without it nobody would give the cluster back. The look tells whether another app has it by now. */
    fun leave() {
        if (state.value.phase == Phase.CAR) return
        scope.launch { events.trySend(ClusterEvent.Leave(look())) }
    }

    private fun recover() {
        val view = ClusterView.entries.find { it.name == store.getString("view", null) } ?: return
        val kills = store.getInt("kills", 0) + 1
        // At once: what is drawn next may be what kills the process.
        store.edit().putInt("kills", kills).commit()
        Log.i(TAG, "killed with $view on the cluster, $kills")
        val known = store.getString("known", null).orEmpty().lines().filter { it.isNotEmpty() }
        events.trySend(ClusterEvent.Recovered(view, store.getInt("start", -1) == starts(), kills, known))
    }

    private suspend fun handle(event: ClusterEvent) {
        val before = state.value
        val (after, steps) = before.on(event, SystemClock.elapsedRealtime())
        _state.value = after
        if (after.phase != before.phase) Log.i(TAG, "${before.phase} -> ${after.phase} ${after.shown} ${after.problem ?: ""}")
        for (step in steps) {
            val answer = try {
                run(step)
            } catch (e: RuntimeException) {
                // The system refused the display or the window.
                Log.w(TAG, "$step", e)
                if (step == ClusterStep.Draw) ClusterEvent.NotDrawn else ClusterEvent.Failed(Problem.REFUSED)
            } ?: continue
            handle(answer)
            // A map goes on without its widgets.
            if (answer !is ClusterEvent.GaveBack && state.value.phase != Phase.OPENING && state.value.phase != Phase.ON) return
        }
    }

    /** What came of it, when that matters. */
    private suspend fun run(step: ClusterStep): ClusterEvent? {
        when (step) {
            ClusterStep.Remember -> withContext(Dispatchers.IO) {
                store.edit().putString("view", state.value.shown.name).putString("known", state.value.known.joinToString("\n"))
                    .putInt("start", starts()).putInt("kills", 0).commit()
            }
            ClusterStep.Forget -> store.edit().clear().apply()
            ClusterStep.Draw -> {
                val display = if (state.value.drawsWidgets(feeds.config.value?.clusterWidgets == true)) clusterDisplay() else null
                if (display == null) overlay.hide() else overlay.show(display)
            }
            ClusterStep.Ask -> if (!ask { it.toCluster() }) return ClusterEvent.Failed(Problem.NO_ANSWER)
            ClusterStep.AskAgain -> {
                if (!ask { it.toCar() }) return ClusterEvent.Failed(Problem.NO_ANSWER)
                delay(SETTLE_MS)
                if (!ask { it.toCluster() }) return ClusterEvent.Failed(Problem.NO_ANSWER)
            }
            ClusterStep.GiveBack -> return ClusterEvent.GaveBack(ask { it.toCar() })
            is ClusterStep.Start -> {
                val display = clusterDisplay() ?: return ClusterEvent.Failed(Problem.LOST_DISPLAY)
                open(CLUSTER_APPS.getValue(step.view), display.displayId)
            }
            ClusterStep.CloseWaze ->
                context.sendBroadcast(Intent(CLOSE_WAZE).setPackage(CLUSTER_APPS.getValue(ClusterView.WAZE).packageName))
        }
        return null
    }

    /**
     * False also when it takes too long. Nothing can stop a call of the vendor's client, so one that hangs goes on, and until it ends
     * nothing else is asked: every request then counts as not sent, and the one for the car's panel is tried again.
     */
    private suspend fun ask(what: (ClusterSignals) -> Boolean): Boolean {
        val car = signals ?: return false
        if (asking?.isActive == true) return false
        val call = scope.async(Dispatchers.IO) { what(car) }.also { asking = it }
        return withTimeoutOrNull(ASK_MS) { call.await() } == true
    }

    /** A task of its own, so the app's own window stays where it is; the same call again brings that task to the front. */
    private fun open(app: ClusterApp, display: Int) = context.startActivity(
        Intent().setClassName(app.packageName, app.activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT),
        ActivityOptions.makeBasic().setLaunchDisplayId(display).toBundle().apply {
            // Hidden API constants: full screen.
            putInt("android:windowingMode", 1)
            putInt("android.activity.windowingMode", 1)
        },
    )

    /** Display 2, else another of its size. Never any other: on the car that would be a wrong screen. */
    private fun clusterDisplay(): Display? {
        val others = displays.displays.filter { it.displayId != Display.DEFAULT_DISPLAY }
        return others.find { it.displayId == 2 }
            ?: others.find { it.mode.physicalWidth == CLUSTER_WIDTH && it.mode.physicalHeight == CLUSTER_HEIGHT }
    }

    private suspend fun look(): Look {
        val windows = windows()
        return withContext(Dispatchers.IO) {
            Look(
                clusterDisplay()?.displayId, signals?.connected == true, windows, CLUSTER_APPS.filterValues(::isInstalled).keys,
                windows.orEmpty().map { it.packageName }.distinct().filter(::isAdded).toSet(),
            )
        }
    }

    /** Null also when it takes too long. A read that hangs is waited for, never repeated. */
    private suspend fun windows(): List<ClusterWindow>? {
        val read = reading?.takeIf { it.isActive } ?: scope.async(Dispatchers.IO) { readWindows() }.also { reading = it }
        return withTimeoutOrNull(READ_MS) { read.await() }
    }

    /** From the system's own report: Android has no other way to tell what an app draws on another display without taking touches. */
    private fun readWindows(): List<ClusterWindow>? {
        if (context.checkSelfPermission(Manifest.permission.DUMP) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val start = SystemClock.elapsedRealtime()
            val (out, into) = ParcelFileDescriptor.createPipe()
            // Another thread: the pipe is much smaller than the report.
            scope.launch(Dispatchers.IO) { into.use { Debug.dumpService("window", it.fileDescriptor, arrayOf("windows")) } }
            val text = ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
            readMs = SystemClock.elapsedRealtime() - start
            windowsFrom(text)
        } catch (e: IOException) {
            null.also { Log.w(TAG, "windows", e) }
        } catch (e: RuntimeException) {
            null.also { Log.w(TAG, "windows", e) }
        }
    }

    private fun isInstalled(app: ClusterApp) = try {
        context.packageManager.getActivityInfo(ComponentName(app.packageName, app.activity), 0).exported
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun isAdded(packageName: String) = try {
        context.packageManager.getApplicationInfo(packageName, 0).flags and ApplicationInfo.FLAG_SYSTEM == 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun starts() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private companion object {
        const val TAG = "DeckCluster"
        const val CLOSE_WAZE = "com.carlosrpg.wazenotify.CLOSE_CLUSTER_WINDOW"
        const val ON_MS = 2_000L
        const val BUSY_MS = 700L
        const val READ_MS = 4_000L
        const val ASK_MS = 2_000L
        /** For the car to leave the view before it is asked for again. Not measured on the car. */
        const val SETTLE_MS = 500L
    }
}
