package com.carlosrpg.cardeck.nav

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.service.notification.StatusBarNotification
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The map apps that are known by name, for a card without a route; any other shows its route too, by its notification's category. */
val MAP_APPS = listOf(
    "com.carlosrpg.waze", "com.waze", "com.google.android.apps.maps", "com.sygic.aura", "net.osmand", "net.osmand.plus",
    "ru.yandex.yandexnavi", "com.here.app.maps", "com.tomtom.gplay.navapp",
)

/** The route that a map app is guiding, read from its notification. Nothing is sent to the app. */
class NavFeed(private val context: Context, private val scope: CoroutineScope) {
    /** In order, and not on the main thread: an arrow has to be drawn and another app's layout made. */
    private val worker = Dispatchers.Default.limitedParallelism(1)

    /** By notification, the first to come first: with two apps guiding, the card must not change with each of their turns. */
    private val routes = LinkedHashMap<String, Route>()
    private val _route = MutableStateFlow<Route?>(null)
    val route: StateFlow<Route?> = _route.asStateFlow()

    fun posted(sbn: StatusBarNotification) {
        val n = sbn.notification
        val guides = n.category == Notification.CATEGORY_NAVIGATION || sbn.packageName in MAP_APPS && sbn.isOngoing
        change {
            // Without directions, or not a map's any more: the route has ended.
            val route = if (guides) guarded("route") { read(sbn) } else null
            if (route == null) routes -= sbn.key else routes[sbn.key] = route
        }
    }

    fun removed(key: String) = change { routes -= key }

    /** The whole list, after the system has connected the listener, or nothing when it lets it go. */
    fun reset(all: List<StatusBarNotification>) {
        change { routes.clear() }
        all.forEach(::posted)
    }

    private fun change(by: () -> Unit) {
        scope.launch(worker) {
            by()
            _route.value = routes.values.firstOrNull()
        }
    }

    /** Null for a notification that only says that the app runs. */
    private fun read(sbn: StatusBarNotification): Route? {
        val n = sbn.notification
        val extras = n.extras
        fun text(key: String) = extras.getCharSequence(key)?.toString()?.ifBlank { null }
        val lines = listOf(text(Notification.EXTRA_TITLE), text(Notification.EXTRA_TEXT))
        val icon = n.getLargeIcon()
        if (icon == null && (n.category != Notification.CATEGORY_NAVIGATION || lines[1] == null)) {
            val (texts, picture) = ownLayout(n) ?: return null
            // One text alone is a status, not a distance and a road.
            return if (texts.size < 2) null else route(sbn, routeText(texts, null), picture)
        }
        val arrow = runCatching { icon?.loadDrawable(context) }.onFailure { Log.w(TAG, "arrow", it) }.getOrNull()
        return route(sbn, routeText(lines, text(Notification.EXTRA_SUB_TEXT)), arrow)
    }

    private fun route(sbn: StatusBarNotification, text: RouteText, arrow: Drawable?): Route? {
        val extras = sbn.notification.extras
        val locale = Locale.getDefault()
        val named = turnNamed(extras.getString("$WAZE.MANEUVER"))
        val shape = if (named == null) arrow?.let(::shape) else null
        val arrival = text.arrival ?: text.duration?.let(::minutesOf)?.let {
            DateFormat.getTimeFormat(context).format(Date(sbn.postTime + it * 60_000L))
        }
        return Route(
            sbn.packageName, named ?: text.turn, shape, extras.metres("$WAZE.TURN_METERS")?.let { metres(it, locale) } ?: text.distance,
            extras.getString("$WAZE.STREET")?.ifBlank { null } ?: text.street, arrival, text.duration,
            extras.metres("$WAZE.REMAINING_METERS")?.let { metres(it, locale) } ?: text.remaining,
        ).takeIf { it.distance != null || it.street != null }
    }

    private fun Bundle.metres(key: String) = getInt(key, 0).takeIf { it > 0 }

    /** What another app wrote or drew can be wrong in any way, and must not take the deck with it. */
    private fun <T> guarded(what: String, read: () -> T?): T? = try {
        read()
    } catch (e: RuntimeException) {
        null.also { Log.w(TAG, what, e) }
    }

    private fun shape(arrow: Drawable): ImageBitmap? = guarded("arrow") {
        val bitmap = arrow.toBitmap(ARROW_PX, ARROW_PX, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(ARROW_PX * ARROW_PX)
        bitmap.getPixels(pixels, 0, ARROW_PX, 0, 0, ARROW_PX, ARROW_PX)
        if (!toShape(pixels, ARROW_PX)) null else createBitmap(ARROW_PX, ARROW_PX)
            .apply { setPixels(pixels, 0, ARROW_PX, 0, 0, ARROW_PX, ARROW_PX) }.asImageBitmap()
    }

    /** The texts from top to bottom and the largest picture of a layout of the app's own, which leaves the usual fields empty. */
    private fun ownLayout(n: Notification): Pair<List<String>, Drawable?>? = guarded("layout") {
        @Suppress("DEPRECATION") val views = n.bigContentView ?: n.contentView
        val texts = mutableListOf<String>()
        val pictures = mutableListOf<Drawable>()
        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            when (view) {
                is ViewGroup -> repeat(view.childCount) { walk(view.getChildAt(it)) }
                is TextView -> view.text?.toString()?.trim()?.ifEmpty { null }?.let(texts::add)
                is ImageView -> view.drawable?.let(pictures::add)
            }
        }
        views?.let {
            walk(it.apply(context, FrameLayout(context)))
            texts to pictures.maxByOrNull { p -> p.intrinsicWidth * p.intrinsicHeight }
        }
    }

    private companion object {
        const val TAG = "DeckNav"
        const val ARROW_PX = 128

        /** The patched Waze gives its next turn as data too. */
        const val WAZE = "com.carlosrpg.wazenotify"
    }
}
