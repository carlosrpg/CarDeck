package com.carlosrpg.cardeck.shell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts the deck with the car, and again after an update of the app. The service checks the setting. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            DeckService.start(context, DeckService.ACTION_BOOT)
        }
    }
}
