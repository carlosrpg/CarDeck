package com.carlosrpg.cardeck.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.carlosrpg.cardeck.messages.Address
import com.carlosrpg.cardeck.messages.Chat
import com.carlosrpg.cardeck.messages.LONG_NAME
import com.carlosrpg.cardeck.messages.LONG_TEXT
import com.carlosrpg.cardeck.messages.MANY_LINES
import com.carlosrpg.cardeck.messages.WhatsApp
import com.carlosrpg.cardeck.messages.chatIn
import com.carlosrpg.cardeck.messages.cut
import com.carlosrpg.cardeck.shell.BootReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the notifications come from, and what is asked of them goes. */
interface AlertsSource {
    fun dismiss(alerts: List<Alert>)
    fun press(alert: Alert, action: AlertAction)

    /** What the notification opens, after its app was asked to come to its place. */
    fun open(alert: Alert)
}

/**
 * Android's own list of notifications, less what is not news, and the conversations in it. Nothing of it is written down or logged: what
 * goes from Android's list goes here too, so a message that its app takes back (its owner's phone has left the car) is gone.
 *
 * [alerts] and [chats] are called on the main thread. [placed] waits until the window of an app is there; false: it is not.
 */
class AlertsFeed(
    private val context: Context, private val scope: CoroutineScope, private val alerts: (List<Alert>) -> Unit,
    private val chats: (List<Chat>) -> Unit, private val placed: suspend (String) -> Boolean,
) : AlertsSource {
    /** In order, and not on the main thread: pictures have to be drawn. Only here [entries] is replaced. */
    private val worker = Dispatchers.Default.limitedParallelism(1)

    @Volatile private var entries = emptyMap<String, Entry>()
    @Volatile private var listener: NotificationListenerService? = null

    fun connected(by: NotificationListenerService) {
        listener = by
        scope.launch(worker) { load() }
    }

    /** What is listed stays: nobody has dealt with it, and the next connection puts it right. */
    fun disconnected() {
        listener = null
    }

    fun posted(sbn: StatusBarNotification) = change {
        // The same one can stop being news: a finished download that starts again.
        val entry = read(sbn)
        if (entry == null) it - sbn.key else it + (sbn.key to entry)
    }

    fun removed(key: String) = change { it - key }

    /**
     * Keeps the link with Android whole, for as long as the process lives: a missed event costs one round, and a link that is down is
     * asked for again.
     */
    suspend fun watch() {
        val name = ComponentName(context, DeckNotificationListener::class.java)
        val manager = context.getSystemService(NotificationManager::class.java)
        var down = 0
        while (true) {
            // First: at a start the system makes the link by itself.
            delay(ROUND_MS)
            if (withContext(worker) { load() }) {
                down = 0
                continue
            }
            if (guarded("access") { manager.isNotificationListenerAccessGranted(name) } == false) {
                // Taken away: what is listed can no longer be dismissed, nor would its end be known.
                change { emptyMap() }
                continue
            }
            down++
            Log.w(TAG, "no link, round $down")
            guarded("link") {
                NotificationListenerService.requestRebind(name)
                // That helps only a link that Android let go on purpose. Any change to a component of this app makes Android bind the
                // listeners that are missing: the boot receiver goes between "on" and "on by default", which are the same.
                if (down > 1) context.packageManager.let { pm ->
                    val boot = ComponentName(context, BootReceiver::class.java)
                    val on = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    val next = if (pm.getComponentEnabledSetting(boot) == on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else on
                    pm.setComponentEnabledSetting(boot, next, PackageManager.DONT_KILL_APP)
                }
            }
        }
    }

    override fun dismiss(alerts: List<Alert>) = change { now ->
        val members = guarded("list") { listener?.activeNotifications }.orEmpty()
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.associate { it.key to it.groupKey }
        val keys = now.dismissed(alerts, members)
        if (keys.isNotEmpty()) guarded("dismiss") { listener?.cancelNotifications(keys.toTypedArray()) }
        now - keys
    }

    override fun press(alert: Alert, action: AlertAction) {
        // By now its app may have changed the buttons.
        val button = entries[alert.key]?.notification?.actions?.getOrNull(action.id)?.takeIf { it.title?.cut(LONG_NAME) == action.title }
        button?.actionIntent?.go()
    }

    override fun open(alert: Alert) {
        val notification = entries[alert.key]?.notification ?: return
        scope.launch {
            if (!placed(alert.app)) return@launch
            val opened = notification.contentIntent?.go() == true
            if (opened && notification.flags and Notification.FLAG_AUTO_CANCEL != 0) dismiss(listOf(alert))
        }
    }

    /** Where WhatsApp Automotive has the conversation; null when it is of another app, or in doubt. */
    internal fun whatsApp(chat: String) = entries.address(chat)

    internal fun markRead(chat: String) {
        entries.of(chat)?.notification?.actions.orEmpty()
            .find { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ }?.actionIntent?.go()
    }

    /** Hands [text] to the app through the answer button of its notification. True says that the app has it, not that it was sent. */
    internal fun reply(chat: String, text: String): Boolean {
        val buttons = entries.of(chat)?.notification?.actions.orEmpty().filter { it.takesText && it.actionIntent != null }
        val named = buttons.find { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY }
        val button = named ?: buttons.firstOrNull() ?: return false
        val answer = Intent()
        val fields = button.remoteInputs
        RemoteInput.addResultsToIntent(fields, answer, Bundle().apply {
            fields.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, text) }
        })
        RemoteInput.setResultsSource(answer, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return button.actionIntent.go(answer)
    }

    private fun change(by: (Map<String, Entry>) -> Map<String, Entry>) {
        scope.launch(worker) { set(by(entries)) }
    }

    private suspend fun set(now: Map<String, Entry>) {
        if (now == entries) return
        entries = now
        val listed = listed(now.values.map { it.notice })
        val talks = now.values.mapNotNull { it.chat }
        withContext(Dispatchers.Main) {
            alerts(listed)
            chats(talks)
        }
    }

    /** The whole list again; what has not changed is not read again. False when there is no link. */
    private suspend fun load(): Boolean {
        val all = guarded("list") { listener?.activeNotifications } ?: return false
        val was = entries
        set(all.mapNotNull { sbn ->
            (was[sbn.key]?.takeIf { it.notice.alert.time == sbn.postTime } ?: read(sbn))?.let { sbn.key to it }
        }.toMap())
        // An empty list is told too: until then nobody knows that there is a feed.
        if (entries.isEmpty()) withContext(Dispatchers.Main) {
            alerts(emptyList())
            chats(emptyList())
        }
        return true
    }

    private fun read(sbn: StatusBarNotification): Entry? = guarded("notification") {
        val n = sbn.notification
        val extras = n.extras
        val ranking = NotificationListenerService.Ranking()
        val traits = Traits(
            n.category, sbn.isClearable, sbn.packageName == context.packageName,
            minimal = listener?.currentRanking?.getRanking(sbn.key, ranking) == true &&
                ranking.importance <= NotificationManager.IMPORTANCE_MIN,
            player = extras.containsKey(Notification.EXTRA_MEDIA_SESSION),
            underWay = extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE),
        )
        if (!traits.isNews) return@guarded null
        val app = nameOf(sbn.packageName)
        val picture = picture(n)
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val chat = if (summary) null else chatIn(sbn, picture)?.copy(app = app)
        val title = chat?.name ?: extras.text(Notification.EXTRA_TITLE, LONG_NAME)
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.take(MANY_LINES)
            ?.joinToString("\n") { it?.cut(LONG_NAME).orEmpty() }.orEmpty().cut(LONG_TEXT)
        val text = chat?.last?.run { if (chat.group && !mine) "$sender: $text" else text }
            ?: extras.text(Notification.EXTRA_BIG_TEXT, LONG_TEXT).ifEmpty { extras.text(Notification.EXTRA_TEXT, LONG_TEXT) }
                .ifEmpty { lines }
        if (title.isEmpty() && text.isEmpty()) return@guarded null
        val actions = n.actions.orEmpty()
        val written = isWritten(
            n.category, chat != null, extras.containsKey(Notification.EXTRA_MESSAGES), extras.containsKey(Notification.EXTRA_TEXT_LINES),
            actions.any { it.takesText },
        )
        val alert = Alert(
            sbn.key, sbn.packageName, app, title.ifEmpty { app }, text, sbn.postTime, written, picture,
            // An answer is given on the page of the messages.
            actions.withIndex().filter { (_, it) -> it.actionIntent != null && !it.title.isNullOrBlank() && !it.takesText }
                .map { (i, it) -> AlertAction(i, it.title.cut(LONG_NAME)) },
            chat?.id,
        )
        val address = extras.getString(WhatsApp.CHAT)?.takeIf { it.isNotEmpty() && sbn.packageName == WhatsApp.PACKAGE }
            ?.let { Address(it, extras.getString(WhatsApp.ACCOUNT).orEmpty()) }
        Entry(Notice(alert, n.group?.let { sbn.groupKey }, summary), chat, address, n)
    }

    /** Errors too: one that is too big or too deep would end the deck, and again at each start for as long as it is there. */
    private fun picture(n: Notification): ImageBitmap? =
        runCatching { n.getLargeIcon()?.loadDrawable(context)?.toBitmap(PICTURE_PX, PICTURE_PX)?.asImageBitmap() }.getOrNull()

    private fun nameOf(app: String) = try {
        context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).cut(LONG_NAME) }
    } catch (_: PackageManager.NameNotFoundException) {
        app
    }

    private fun PendingIntent.go(with: Intent? = null) = try {
        send(context, 0, with)
        true
    } catch (_: PendingIntent.CanceledException) {
        false
    }

    /** What another app wrote can be wrong in any way, and the system refuses a listener that it has let go. Only the kind is logged. */
    private inline fun <T> guarded(what: String, read: () -> T?): T? = try {
        read()
    } catch (e: RuntimeException) {
        null.also { Log.w(TAG, "$what: ${e.javaClass.simpleName}") }
    }

    private fun Bundle.text(key: String, most: Int) = getCharSequence(key)?.cut(most)?.trim().orEmpty()

    private val Notification.Action.takesText get() = remoteInputs.orEmpty().any { it.allowFreeFormInput }

    private companion object {
        const val TAG = "DeckAlerts"
        const val ROUND_MS = 30_000L
        const val PICTURE_PX = 192
    }
}
