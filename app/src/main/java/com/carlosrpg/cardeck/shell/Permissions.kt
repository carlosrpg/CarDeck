package com.carlosrpg.cardeck.shell

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.notifications.DeckNotificationListener
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.Tasks

/**
 * What only a computer can give the deck: the car has no settings page for it, so the owner types [commands]. The first two it cannot
 * float without; each of the others is for what [gives] says, and all the rest works without it.
 */
enum class Permissions(@param:StringRes val title: Int, @param:StringRes val gives: Int, private vararg val asks: String) {
    OVERLAY(R.string.need_overlay, R.string.gives_overlay, "appops set --user USER com.carlosrpg.cardeck SYSTEM_ALERT_WINDOW allow"),

    /** The app then adds its own service to the list, which keeps the other apps' services and mends it after a force-stop. */
    ACCESSIBILITY(R.string.need_accessibility, R.string.gives_accessibility, grant("WRITE_SECURE_SETTINGS")),

    /** Without it the deck floats, but an app that is already open somewhere else cannot be moved to its card. */
    TASKS(R.string.need_tasks, R.string.gives_tasks, grant("DUMP"), grant("PACKAGE_USAGE_STATS")),

    /** The apps' media sessions, and the route of the map app. */
    NOTIFICATIONS(
        R.string.need_notifications, R.string.gives_notifications, "cmd notification allow_listener $LISTENER USER",
    ),

    /**
     * For the weather and the GPS speed. A forecast needs no more than an area, but the car may have no other source of a position than
     * its GPS, which Android gives only with the fine one; and the deck is no activity, so it needs the one for the background too.
     */
    LOCATION(
        R.string.need_location, R.string.gives_location, grant("ACCESS_COARSE_LOCATION"), grant("ACCESS_FINE_LOCATION"),
        grant("ACCESS_BACKGROUND_LOCATION"),
    ),

    /** Asked for only where QuickSettings does not listen for the deck. */
    MICROPHONE(R.string.talk_need_microphone, R.string.talk_gives_microphone, grant("RECORD_AUDIO")),

    /** Android still asks each time. Without it Android may first ask for this, on a page that the car may not have. */
    UPDATES(R.string.need_updates, R.string.gives_updates, "appops set --user USER com.carlosrpg.cardeck REQUEST_INSTALL_PACKAGES allow");

    /** For the Android [user] that the car runs the apps as: without its number the shell would give some of them to another. */
    fun commands(user: Int = Process.myUid() / UIDS_PER_USER) = asks.map { "adb shell ${it.replace("USER", "$user")}" }

    companion object {
        /** All that is not there yet. */
        fun lacking(context: Context) = entries.filter { it.lacks(context) }

        /** All but the deck's own microphone where it is of no use: only QuickSettings can listen there. */
        fun useful(context: Context) = entries.filter {
            it != MICROPHONE || context.deck.ear.missing() != R.string.talk_needs_quicksettings
        }

        /** The last answer of [ask]; null: not asked yet. */
        @Volatile private var overlay: Boolean? = null

        /** Asks the system for [missing], which may take long to answer: not on the main thread. */
        fun ask(context: Context) {
            overlay = Settings.canDrawOverlays(context)
        }

        /** What the deck cannot float without. Looked at several times a second, on the main thread, so it asks nobody. */
        fun missing() = listOfNotNull(
            OVERLAY.takeIf { overlay != true }, ACCESSIBILITY.takeIf { DeckAccessibilityService.running.value == null },
        )

        private fun Permissions.lacks(context: Context) = when (this) {
            OVERLAY -> !Settings.canDrawOverlays(context)
            ACCESSIBILITY -> DeckAccessibilityService.running.value == null
            TASKS -> !Tasks.readable(context)
            NOTIFICATIONS -> !hearsNotifications(context)
            LOCATION -> LOCATIONS.any { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            MICROPHONE -> context.deck.ear.missing() == R.string.talk_no_ear
            UPDATES -> !context.packageManager.canRequestPackageInstalls()
        }

        fun hearsNotifications(context: Context) = context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(context, DeckNotificationListener::class.java))

        private val LOCATIONS = listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
    }
}

/** Short, as the shell takes it, and as [DeckNotificationListener] is called. */
private const val LISTENER = "com.carlosrpg.cardeck/.notifications.DeckNotificationListener"
private const val UIDS_PER_USER = 100_000

/** The [command] as the screen shows it: a line ends only at a space or after a slash, or half a name would pass for the whole one. */
internal fun toRead(command: String) = command.replace("-", "-\u2060").replace("/", "/\u200B")

private fun grant(permission: String) = "pm grant --user USER com.carlosrpg.cardeck android.permission.$permission"
