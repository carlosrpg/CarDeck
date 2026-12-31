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
 * hidden wherever that of a conversation is. [chat]: the conversation it shows, where it can be read aloud and answered.
 */
data class Alert(
    val key: String, val app: String, val appName: String, val title: String, val text: String, val time: Long,
    val message: Boolean = false, val picture: ImageBitmap? = null, val actions: List<AlertAction> = emptyList(),
    val chat: String? = null,
)

/** [ready] false: Android's list has not come yet. [seen]: when the driver last looked at the list. */
data class AlertsState(val ready: Boolean = false, val all: List<Alert> = emptyList(), val seen: Long = 0) {
    val unread get() = all.count { it.time > seen }

    /** The app that wrote last first, and so within it. */
    val byApp by lazy { all.sortedByDescending { it.time }.groupBy { it.app }.values.toList() }
    val newest get() = byApp.flatten().sortedByDescending { it.time }

    fun without(keys: Set<String>) = copy(all = all.filter { it.key !in keys })
    fun looked() = copy(seen = maxOf(seen, all.maxOfOrNull { it.time } ?: 0))
}

/** What the interface reads and asks of the notifications. Without a [source] it is the simulation. Main thread only. */
class Alerts(first: AlertsState = AlertsState(), private val source: AlertsSource? = null) {
    private val _state = MutableStateFlow(first)
    val state: StateFlow<AlertsState> = _state.asStateFlow()

    /** All that there are now. */
    fun show(all: List<Alert>) = _state.update { it.copy(ready = true, all = all) }

    /** Only those the driver has seen on the list: one that arrives meanwhile stays. */
    fun dismiss(keys: Set<String>) {
        val seen = _state.value.all.filter { it.key in keys }
        _state.update { it.without(keys) }
        source?.dismiss(seen)
    }

    /** The real one stays until its app takes it away. */
    fun press(alert: Alert, action: AlertAction) = source?.press(alert, action) ?: dismiss(setOf(alert.key))

    /** After its app was asked to open. */
    fun open(alert: Alert) = source?.open(alert) ?: Unit

    fun look() = _state.update(AlertsState::looked)
}
