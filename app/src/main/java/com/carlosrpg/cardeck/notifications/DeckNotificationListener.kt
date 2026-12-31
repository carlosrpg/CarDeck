package com.carlosrpg.cardeck.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.carlosrpg.cardeck.shell.deck

/**
 * The deck's one ear for notifications; the access that is granted to it also lets the deck see the apps' media sessions. It keeps
 * nothing: each feed takes what is its own from the same calls. The system gives the whole list again whenever it connects, so nothing
 * is lost with the process. **Its name is in the adb command that the owner types: renaming it takes the access away.**
 */
class DeckNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        // The access may have been taken away in between.
        val all = runCatching { activeNotifications }.getOrNull().orEmpty()
        deck.nav.reset(all.toList())
        deck.alertsFeed?.connected(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        deck.nav.posted(sbn)
        deck.alertsFeed?.posted(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        deck.nav.removed(sbn.key)
        deck.alertsFeed?.removed(sbn.key)
    }

    override fun onListenerDisconnected() {
        deck.nav.reset(emptyList())
        deck.alertsFeed?.disconnected()
    }
}
