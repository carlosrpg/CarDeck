package com.carlosrpg.cardeck.notifications

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A button that the app put on its notification. */
data class AlertAction(val id: Int, val title: String)

/**
 * One notification. [app] is the package, [appName] what the driver knows it by. [message]: somebody wrote it, so its text is
 * hidden wherever that of a conversation is.
 */
data class Alert(
    val key: String, val app: String, val appName: String, val title: String, val text: String, val time: Long,
    val message: Boolean = false, val picture: ImageBitmap? = null, val actions: List<AlertAction> = emptyList(),
)

/** [ready] false: this version cannot read them yet. [seen]: when the driver last looked at the list. */
data class AlertsState(val ready: Boolean = false, val all: List<Alert> = emptyList(), val seen: Long = 0) {
    val unread get() = all.count { it.time > seen }

    /** The app that wrote last first, and so within it. */
    val byApp by lazy { all.sortedByDescending { it.time }.groupBy { it.app }.values.toList() }
    val newest get() = byApp.flatten().sortedByDescending { it.time }

    fun without(keys: Set<String>) = copy(all = all.filter { it.key !in keys })
    fun looked() = copy(seen = maxOf(seen, all.maxOfOrNull { it.time } ?: 0))
}

/**
 * What the interface reads and asks of the notifications. **There is no real feed yet**: without one there is nothing on the list, so
 * nothing to ask either. The one to come fills [state] from the listener, and [dismiss] and [press] go to Android.
 */
class Alerts(first: AlertsState = AlertsState()) {
    private val _state = MutableStateFlow(first)
    val state: StateFlow<AlertsState> = _state.asStateFlow()

    /** Only those the driver has seen on the list: one that arrives meanwhile stays. */
    fun dismiss(keys: Set<String>) = _state.update { it.without(keys) }

    @Suppress("UNUSED_PARAMETER")
    fun press(alert: Alert, action: AlertAction) = dismiss(setOf(alert.key))

    fun look() = _state.update(AlertsState::looked)
}
