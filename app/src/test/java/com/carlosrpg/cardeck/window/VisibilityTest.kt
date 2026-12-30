package com.carlosrpg.cardeck.window

import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.model.PxRect
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class VisibilityTest {
    private val cell = PxRect(188, 89, 1418, 897)
    private val all = PxRect(0, 0, 1440, 1920)

    private fun screen(vararg apps: AppWindow) = ScreenState(apps.toList(), keyboard = null)

    private fun reason(
        gear: Gear = Gear.P,
        camera: Camera = Camera.OFF,
        screen: ScreenState? = screen(),
        placed: Map<String, PxRect> = mapOf("map" to cell),
        arranging: Set<String> = emptySet(),
        ownPage: Boolean = false,
    ) = hideReason(gear, camera, screen, placed, arranging, ownPage)

    @Test
    fun `camera status codes`() {
        assertThat(cameraFrom(connected = true, video = 1, reversing = 1)).isEqualTo(Camera.OFF)
        assertThat(cameraFrom(connected = true, video = 2, reversing = 1)).isEqualTo(Camera.ON)
        assertThat(cameraFrom(connected = true, video = null, reversing = 2)).isEqualTo(Camera.ON)
        assertThat(cameraFrom(connected = true, video = null, reversing = 1)).isEqualTo(Camera.SILENT)
        assertThat(cameraFrom(connected = true, video = 1, reversing = null)).isEqualTo(Camera.SILENT)
        assertThat(cameraFrom(connected = false, video = 2, reversing = 2)).isEqualTo(Camera.NOT_CONNECTED)
    }

    @Test
    fun `reverse and the camera hide the deck whatever else is true`() {
        for (camera in Camera.entries) {
            assertThat(reason(Gear.R, camera, arranging = setOf("map"))).isEqualTo(HideReason.REVERSE)
        }
        for (gear in Gear.entries - Gear.R) {
            assertThat(reason(gear, Camera.ON, arranging = setOf("map"))).isEqualTo(HideReason.CAMERA)
        }
    }

    @Test
    fun `what the car does not tell hides the deck`() {
        for (camera in Camera.entries - Camera.ON) assertThat(reason(Gear.UNKNOWN, camera)).isEqualTo(HideReason.CAR_UNKNOWN)
        assertThat(reason(Gear.D, Camera.SILENT)).isEqualTo(HideReason.CAR_UNKNOWN)
        assertThat(reason(Gear.P, Camera.SILENT)).isNull()
    }

    @Test
    fun `without the camera service only the gear counts`() {
        for (gear in Gear.entries - Gear.R - Gear.UNKNOWN) assertThat(reason(gear, Camera.NOT_CONNECTED)).isNull()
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
        assertThat(reason(screen = screen(AppWindow("video", all)), arranging = setOf("video"))).isNull()
        assertThat(reason(screen = screen(AppWindow(null, all)), arranging = setOf("video"))).isNull()
        assertThat(reason(screen = screen(AppWindow("settings", all)), arranging = setOf("video"))).isEqualTo(HideReason.OTHER_APP)
    }
}
