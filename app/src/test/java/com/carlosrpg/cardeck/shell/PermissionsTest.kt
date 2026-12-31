package com.carlosrpg.cardeck.shell

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PermissionsTest {
    /** They are copied by hand into a computer, and are in docs/ARCHITECTURE.md. */
    @Test
    fun `the commands name the user of the car and the listener as it is called`() {
        assertThat(Permissions.entries.flatMap { it.commands(10) }).containsExactly(
            "adb shell appops set --user 10 com.carlosrpg.cardeck SYSTEM_ALERT_WINDOW allow",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.WRITE_SECURE_SETTINGS",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.DUMP",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.PACKAGE_USAGE_STATS",
            "adb shell cmd notification allow_listener com.carlosrpg.cardeck/.notifications.DeckNotificationListener 10",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_COARSE_LOCATION",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_FINE_LOCATION",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_BACKGROUND_LOCATION",
            "adb shell pm grant --user 10 com.carlosrpg.cardeck android.permission.RECORD_AUDIO",
            "adb shell appops set --user 10 com.carlosrpg.cardeck REQUEST_INSTALL_PACKAGES allow",
        ).inOrder()
        assertThat(com.carlosrpg.cardeck.notifications.DeckNotificationListener::class.java.name)
            .isEqualTo("com.carlosrpg.cardeck" + ".notifications.DeckNotificationListener")
    }

    @Test
    fun `what is on the screen is the command, with a place to break after the slash`() {
        Permissions.entries.flatMap { it.commands(10) }.forEach { command ->
            assertThat(toRead(command).filterNot { it in "\u2060\u200B" }).isEqualTo(command)
        }
        assertThat(toRead("--user a.b/.c")).isEqualTo("-\u2060-\u2060user a.b/\u200B.c")
    }
}
