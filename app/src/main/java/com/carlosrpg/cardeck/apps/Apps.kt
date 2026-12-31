package com.carlosrpg.cardeck.apps

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.text.Collator
import java.text.Normalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An app with an icon in a launcher, the car's own included. [resizable] false: it says that it only runs on the whole screen. */
class InstalledApp(val packageName: String, val name: String, val icon: ImageBitmap?, val resizable: Boolean)

/** The apps that can be opened, kept up to date. */
class Apps(private val context: Context, private val scope: CoroutineScope) {
    private val _installed = MutableStateFlow<List<InstalledApp>>(emptyList())

    /** By name. Empty until the icons are read, a moment after the start. */
    val installed: StateFlow<List<InstalledApp>> = _installed.asStateFlow()
    private var reading: Job? = null

    /** Packages whose name and icon have to be read again. Main thread only. */
    private val changed = HashSet<String>()

    /** From the main thread. [onChange] gets the packages after an app was installed or removed. */
    fun start(onChange: (Set<String>) -> Unit) {
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                intent.data?.schemeSpecificPart?.let(changed::add)
                refresh(onChange)
            }
        }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        context.registerReceiver(changes, filter)
        refresh(onChange)
    }

    private fun refresh(onChange: (Set<String>) -> Unit) {
        reading?.cancel()
        reading = scope.launch {
            // An update is a removal and an addition.
            delay(SETTLE_MS)
            onChange(packages())
            val stale = changed.toSet()
            val known = _installed.value.filter { it.packageName !in stale }.associateBy { it.packageName }
            _installed.value = withContext(Dispatchers.IO) {
                val byName = compareBy(Collator.getInstance()) { app: InstalledApp -> app.name }
                launchers().map { app ->
                    ensureActive()
                    val pm = context.packageManager
                    known[app.packageName] ?: InstalledApp(app.packageName, app.loadLabel(pm).toString(), icon(app), isResizable(app))
                }.sortedWith(byName)
            }
            changed -= stale
        }
    }

    suspend fun packages() = withContext(Dispatchers.IO) { launchers().mapTo(HashSet()) { it.packageName } as Set<String> }

    fun find(packageName: String) = installed.value.find { it.packageName == packageName }

    /** A file manager: what declares itself one, then those that do not. */
    fun fileManager(): String? {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES)
        val declared = context.packageManager.queryIntentActivities(query, 0).map { it.activityInfo.packageName }
        return (declared + FILE_MANAGERS).firstOrNull { find(it) != null }
    }

    /** Ends what Android lets an ordinary app end: not an app that is on the screen, or that works in the background (music, a route). */
    fun kill(packageName: String) = context.getSystemService(ActivityManager::class.java).killBackgroundProcesses(packageName)

    private fun launchers(): List<ActivityInfo> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(query, 0).map { it.activityInfo }
            .filter { it.packageName != context.packageName }.distinctBy { it.packageName }
    }

    private fun icon(app: ActivityInfo): ImageBitmap? = try {
        val drawable = app.loadIcon(context.packageManager)
        Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, ICON_PX, ICON_PX)
            drawable.draw(Canvas(it))
        }.asImageBitmap()
    } catch (e: RuntimeException) {
        // Another app's resources: anything can be wrong with them.
        null.also { Log.w(TAG, app.packageName, e) }
    }

    /** From a field that is not public. When it cannot be read the app is tried in a window, and its card says what became of it. */
    private fun isResizable(app: ActivityInfo): Boolean = try {
        ActivityInfo::class.java.getField("resizeMode").getInt(app) != UNRESIZEABLE
    } catch (_: ReflectiveOperationException) {
        true
    }

    private companion object {
        const val TAG = "DeckApps"
        const val SETTLE_MS = 500L
        const val ICON_PX = 160
        /** `ActivityInfo.RESIZE_MODE_UNRESIZEABLE`. */
        const val UNRESIZEABLE = 0
        val FILE_MANAGERS = listOf(
            "com.google.android.documentsui", "com.android.documentsui", "com.google.android.apps.nbu.files", "com.mixplorer",
            "com.lonelycatgames.Xplore", "com.ghisler.android.TotalCommander", "com.alphainventor.filemanager", "me.zhanghai.android.files",
            "com.cxinventor.file.explorer", "com.estrongs.android.pop",
        )
    }
}

/** The apps whose name has [query] in it, whatever the accents and the case; the [favourites] first, in their order. */
fun <T> search(all: List<T>, query: String, favourites: List<String>, name: (T) -> String, packageName: (T) -> String): List<T> {
    val wanted = plain(query)
    val found = all.filter { wanted in plain(name(it)) }
    val byPackage = found.associateBy(packageName)
    val first = favourites.mapNotNull(byPackage::get)
    return first + (found - first.toSet())
}

private val ACCENTS = Regex("\\p{Mn}+")
private fun plain(text: String) = Normalizer.normalize(text.trim(), Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()
