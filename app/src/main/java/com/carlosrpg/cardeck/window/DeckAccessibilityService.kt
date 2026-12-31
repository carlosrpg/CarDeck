package com.carlosrpg.cardeck.window

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import com.carlosrpg.cardeck.model.PxRect
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The deck's eyes: which app windows are on the centre display, where, and whether a keyboard is up. It also sends Back, and gives
 * [PaneHost] the only kind of window that can lie over the car's bars. It reads no content of any app.
 */
class DeckAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val changed = Channel<Unit>(Channel.CONFLATED)

    /**
     * Whose window each id is. Told by events, or asked of the window itself, which waits for the app's main thread. Kept when a window
     * goes: ids are not used twice, and one that comes back unknown would hide the deck for a moment.
     */
    private val owners = ConcurrentHashMap<Int, String>()
    private val asked = ConcurrentHashMap.newKeySet<Int>()
    private var freshAt = 0L
    @Volatile private var eventAt = 0L

    override fun onServiceConnected() {
        attempts = 0
        _running.value = this
        scope.launch {
            for (signal in changed) {
                val state = try {
                    read()
                } catch (e: RuntimeException) {
                    Log.w(TAG, "window list", e)
                    null
                }
                readAt = SystemClock.elapsedRealtime()
                _screen.value = state
            }
        }
        // Not every change of a window's bounds sends an event.
        scope.launch {
            while (true) {
                changed.trySend(Unit)
                delay(POLL_MS)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        eventAt = SystemClock.elapsedRealtime()
        val owner = event.packageName?.toString()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && owner != null && event.windowId >= 0) {
            owners[event.windowId] = owner
        }
        changed.trySend(Unit)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        if (_running.value === this) {
            _running.value = null
            _screen.value = null
        }
        super.onDestroy()
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)

    /**
     * The list comes from a cache in this process that only an event empties, so one read at the wrong moment can stay for good, and not
     * every change sends an event. To set the service's info again is the only call of Android 11 that empties it.
     */
    private fun freshen() {
        if (!wanted) return
        val now = SystemClock.elapsedRealtime()
        if (now - freshAt < if (now - eventAt < BUSY_MS) POLL_MS else IDLE_MS) return
        serviceInfo = serviceInfo ?: return
        freshAt = now
    }

    /** Null: the system gave nothing, so nothing is known. */
    private fun read(): ScreenState? {
        freshen()
        val windows = windows
        if (windows.isEmpty()) return null
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }.map {
            val owner = owners[it.id]
            if (owner == null) ask(it)
            AppWindow(owner, it.bounds())
        }
        return ScreenState(
            // One that has no size yet, as while an app starts again after a move, covers nothing.
            apps.filter { it.packageName != packageName && it.bounds.width > 0 && it.bounds.height > 0 },
            windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.bounds(),
        )
    }

    private fun ask(window: AccessibilityWindowInfo) {
        if (!asked.add(window.id)) return
        scope.launch(Dispatchers.IO) {
            try {
                window.root?.packageName?.let {
                    owners[window.id] = it.toString()
                    changed.trySend(Unit)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "window ${window.id}", e)
            } finally {
                asked.remove(window.id)
            }
        }
    }

    private fun AccessibilityWindowInfo.bounds() = Rect().also(::getBoundsInScreen).let { PxRect(it.left, it.top, it.right, it.bottom) }

    companion object {
        private const val TAG = "DeckAccess"
        private const val POLL_MS = 500L
        /** How long after an event the list may still be changing, and how old it may get when nothing happens. */
        private const val BUSY_MS = 3_000L
        private const val IDLE_MS = 2_000L
        private const val STALE_MS = 3_000L

        private val _running = MutableStateFlow<DeckAccessibilityService?>(null)
        /** Null while the service is not connected: the deck cannot float. */
        val running: StateFlow<DeckAccessibilityService?> = _running.asStateFlow()

        private val _screen = MutableStateFlow<ScreenState?>(null)
        /** Null: unknown. For decisions use [current], which also doubts an old reading. */
        val screen: StateFlow<ScreenState?> = _screen.asStateFlow()

        @Volatile
        private var readAt = 0L

        /** The deck is open. Otherwise nothing depends on the list, and to keep it fresh is work for the system too. */
        @Volatile
        var wanted = false

        fun current() = _screen.value.takeIf { SystemClock.elapsedRealtime() - readAt < STALE_MS }

        private const val BIND_MS = 3_000L
        private val enabling = Mutex()

        /** Times the service was put in the list without being bound since. */
        private var attempts = 0

        /** The user asks for the deck again: worth trying again too. */
        fun retry() {
            attempts = 0
        }

        fun mayEnable(context: Context) =
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        /**
         * With the owner's one-time adb grant the app switches this service on itself, keeping every other service listed. A
         * force-stop takes it off the list, and Android 11 binds a service again only after it was off the list for a moment.
         */
        suspend fun enable(context: Context) = enabling.withLock {
            if (!mayEnable(context)) return@withLock
            if (_running.value != null || attempts == MAX_ATTEMPTS) return@withLock
            // Left between its two writes, the service would stay off the list.
            withContext(NonCancellable) { write(context) }
            // Until it is bound another call would only start over.
            delay(BIND_MS)
        }

        private suspend fun write(context: Context) {
            try {
                val others = others(context) ?: return Unit.also { Log.w(TAG, "the list of services cannot be read: not written") }
                attempts++
                val own = ComponentName(context, DeckAccessibilityService::class.java).flattenToShortString()
                Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                Settings.Secure.putString(context.contentResolver, SERVICES, others.joinToString(":"))
                delay(1_000)
                Settings.Secure.putString(context.contentResolver, SERVICES, ((others(context) ?: others) + own).joinToString(":"))
            } catch (e: RuntimeException) {
                Log.w(TAG, "settings", e)
            }
        }

        private fun others(context: Context): List<String>? {
            val on = context.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            return otherServices(Settings.Secure.getString(context.contentResolver, SERVICES), context.packageName, on.isNotEmpty())
        }

        private const val SERVICES = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        private const val MAX_ATTEMPTS = 3
    }
}

/**
 * The entries of the system's list of enabled services that are not of [ownPackage]. Null: do not write the list, because it could not
 * be read and [anyOn], some service is on that would be lost.
 */
fun otherServices(list: String?, ownPackage: String, anyOn: Boolean): List<String>? =
    if (list == null && anyOn) null else list.orEmpty().split(':').filter { it.isNotBlank() && !it.startsWith("$ownPackage/") }
