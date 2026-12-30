package com.carlosrpg.cardeck.shell

import android.content.Context
import android.provider.Settings
import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.Tasks

/** What only a computer can give the deck: the car has no settings page for it, so the owner types [commands]. */
enum class Permissions(@param:StringRes val title: Int, val commands: List<String>) {
    OVERLAY(R.string.need_overlay, listOf("adb shell appops set com.carlosrpg.cardeck SYSTEM_ALERT_WINDOW allow")),

    /** The app then adds its own service to the list, which keeps the other apps' services and mends it after a force-stop. */
    ACCESSIBILITY(R.string.need_accessibility, listOf("adb shell pm grant com.carlosrpg.cardeck android.permission.WRITE_SECURE_SETTINGS")),

    /** Without it the deck floats, but an app that is already open somewhere else cannot be moved to its card. */
    TASKS(
        R.string.need_tasks,
        listOf(
            "adb shell pm grant com.carlosrpg.cardeck android.permission.DUMP",
            "adb shell pm grant com.carlosrpg.cardeck android.permission.PACKAGE_USAGE_STATS",
        ),
    );

    companion object {
        /** All that is not there yet. */
        fun lacking(context: Context) = entries.filter {
            when (it) {
                OVERLAY -> !Settings.canDrawOverlays(context)
                ACCESSIBILITY -> DeckAccessibilityService.running.value == null
                TASKS -> !Tasks.readable(context)
            }
        }

        /** What the deck cannot float without. */
        fun missing(context: Context) = lacking(context) - TASKS
    }
}
