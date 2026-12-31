package com.carlosrpg.cardeck.window

import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class VisibilityTest {
    private val cell = PxRect(188, 89, 1418, 897)
    private val below = PxRect(188, 916, 1418, 1449)
    private val all = PxRect(0, 0, 1440, 1920)

    private fun screen(vararg apps: AppWindow) = ScreenState(apps.toList(), keyboard = null)

    private fun reason(
        gear: Gear = Gear.P,
        camera: Camera = Camera.OFF,
        screen: ScreenState? = screen(),
        placed: Map<String, PxRect> = mapOf("map" to cell),
        arranging: Map<String, PxRect> = emptyMap(),
        ownPage: Boolean = false,
    ) = hideReason(gear, camera, screen, placed, arranging, ownPage)

    @Test
    fun `reverse and the camera hide the deck whatever else is true`() {
        for (camera in Camera.entries) {
            assertThat(reason(Gear.R, camera, arranging = mapOf("map" to cell))).isEqualTo(HideReason.REVERSE)
        }
        for (gear in Gear.entries - Gear.R) {
            assertThat(reason(gear, Camera.ON, arranging = mapOf("map" to cell))).isEqualTo(HideReason.CAMERA)
        }
    }

    @Test
    fun `what the car does not tell hides the deck`() {
        for (camera in Camera.entries - Camera.ON - Camera.LOST) assertThat(reason(Gear.UNKNOWN, camera)).isEqualTo(HideReason.CAR_UNKNOWN)
        assertThat(reason(Gear.D, Camera.SILENT)).isEqualTo(HideReason.CAR_UNKNOWN)
        assertThat(reason(Gear.P, Camera.SILENT)).isNull()
    }

    @Test
    fun `without the camera service, or before it has a value, only the gear counts`() {
        for (gear in Gear.entries - Gear.R - Gear.UNKNOWN) for (camera in listOf(Camera.NOT_CONNECTED, Camera.NOT_REPORTED)) {
            assertThat(reason(gear, camera)).isNull()
        }
    }

    @Test
    fun `a camera lost while it was on hides the deck, except in park`() {
        for (gear in Gear.entries - Gear.R - Gear.P) assertThat(reason(gear, Camera.LOST)).isEqualTo(HideReason.CAMERA)
        assertThat(reason(Gear.P, Camera.LOST)).isNull()
    }

    @Test
    fun `an unknown screen and our own page hide the deck`() {
        assertThat(reason(screen = null)).isEqualTo(HideReason.SCREEN_UNKNOWN)
        assertThat(reason(ownPage = true)).isEqualTo(HideReason.OWN_PAGE)
    }

    @Test
    fun `a placed app stays, in its place, with its dialogs`() {
        assertThat(reason(screen = screen(AppWindow("map", cell)))).isNull()
        assertThat(reason(screen = screen(AppWindow("other", PxRect(300, 200, 900, 600)), AppWindow("map", cell)))).isNull()
        assertThat(reason(screen = screen(AppWindow("map", all)))).isEqualTo(HideReason.OTHER_APP)
    }

    @Test
    fun `any other app hides the deck, also one whose name is not known`() {
        assertThat(reason(screen = screen(AppWindow("settings", all), AppWindow("map", cell)))).isEqualTo(HideReason.OTHER_APP)
        assertThat(reason(screen = screen(AppWindow(null, all)))).isEqualTo(HideReason.OTHER_APP)
        assertThat(reason(screen = screen(AppWindow("com.desaysv.vehicle.carplayapp", all)))).isEqualTo(HideReason.PROJECTION)
    }

    @Test
    fun `an app being arranged may be anywhere, another may not`() {
        assertThat(reason(screen = screen(AppWindow("video", all)), arranging = mapOf("video" to below))).isNull()
        assertThat(reason(screen = screen(AppWindow(null, all)), arranging = mapOf("video" to below))).isNull()
        assertThat(reason(screen = screen(AppWindow("settings", all)), arranging = mapOf("video" to below))).isEqualTo(HideReason.OTHER_APP)
    }

    @Test
    fun `a sign-in inside the cell of an app being arranged is that app's, a full screen one hides the deck until it closes`() {
        val coming = mapOf("video" to below)
        assertThat(reason(screen = screen(AppWindow("login", below)), arranging = coming)).isNull()
        assertThat(reason(screen = screen(AppWindow("login", all), AppWindow("map", cell)))).isEqualTo(HideReason.OTHER_APP)
        assertThat(reason(screen = screen(AppWindow("map", cell)))).isNull()
    }

    @Test
    fun `an app is moved again only where it is still seen`() {
        val map = AppWindow("map", cell)
        assertThat(isInPlace(listOf(AppWindow("video", below), map, AppWindow("launcher", all)), "map", cell)).isTrue()
        assertThat(isInPlace(listOf(AppWindow("launcher", all)), "map", cell)).isFalse()
        assertThat(isInPlace(emptyList(), "map", cell)).isFalse()
        assertThat(isInPlace(listOf(AppWindow("map", all)), "map", cell)).isFalse()
        assertThat(isInPlace(listOf(AppWindow("login", PxRect(300, 200, 900, 600)), map), "map", cell)).isFalse()
        assertThat(isInPlace(listOf(AppWindow(null, cell), map), "map", cell)).isFalse()
        assertThat(isInPlace(null, "map", cell)).isFalse()
    }
}
