package com.carlosrpg.cardeck.shell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts the deck with the car, and after an update of the app opens it again if it was open. The service checks the setting. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> DeckService.start(context, DeckService.ACTION_BOOT)
            Intent.ACTION_MY_PACKAGE_REPLACED -> DeckService.start(context, DeckService.ACTION_UPDATED)
        }
    }
}
