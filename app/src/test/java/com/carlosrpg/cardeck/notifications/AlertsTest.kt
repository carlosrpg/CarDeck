package com.carlosrpg.cardeck.notifications

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class AlertsTest {
    private fun alert(key: String, app: String, time: Long) = Alert(key, app, app, key, "", time)
    private val state = AlertsState(true, listOf(alert("1", "x", 1), alert("2", "y", 2), alert("3", "x", 3)), seen = 2)

    @Test
    fun `the app that wrote last is first, with all of its own under it`() {
        assertThat(state.byApp.map { group -> group.map { it.key } }).containsExactly(listOf("3", "1"), listOf("2")).inOrder()
        assertThat(state.newest.map { it.key }).containsExactly("3", "2", "1").inOrder()
    }

    @Test
    fun `new is what came since the driver last looked`() {
        assertThat(state.unread).isEqualTo(1)
        val looked = state.looked()
        assertThat(looked.unread).isEqualTo(0)
        assertThat(looked.copy(all = looked.all + alert("4", "y", 4)).unread).isEqualTo(1)
        // With the list emptied, the old ones are still not new.
        assertThat(looked.without(setOf("1", "2", "3")).looked().seen).isEqualTo(3)
    }

    @Test
    fun `one that arrives while the list is cleared stays`() {
        val alerts = Alerts(state.copy(all = state.all + alert("4", "y", 4)))
        alerts.dismiss(setOf("1", "2", "3"))
        assertThat(alerts.state.value.all.map { it.key }).containsExactly("4")
    }
}
