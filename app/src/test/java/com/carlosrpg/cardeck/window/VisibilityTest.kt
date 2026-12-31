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
    fun `a screen that is unknown for a moment while the deck moves apps does not hide it`() {
        val seen = LastSeen()
        val map = screen(AppWindow("map", cell))
        seen.look(map, moving = true, now = 1_000)
        val during = seen.look(null, moving = true, now = 1_250)
        assertThat(during).isEqualTo(map)
        assertThat(reason(screen = during)).isNull()
        // All else hides it at once as ever.
        assertThat(reason(Gear.R, screen = during)).isEqualTo(HideReason.REVERSE)
        assertThat(reason(camera = Camera.ON, screen = during)).isEqualTo(HideReason.CAMERA)
        assertThat(reason(Gear.UNKNOWN, screen = during)).isEqualTo(HideReason.CAR_UNKNOWN)
        assertThat(reason(screen = during, ownPage = true)).isEqualTo(HideReason.OWN_PAGE)
        // It ends, and does not begin again before something is seen.
        assertThat(seen.look(null, moving = true, now = 1_000 + LastSeen.GRACE_MS)).isNull()
        assertThat(seen.look(null, moving = true, now = 1_250 + LastSeen.GRACE_MS)).isNull()
        assertThat(seen.look(map, moving = true, now = 9_000)).isEqualTo(map)
        assertThat(seen.look(null, moving = true, now = 9_250)).isEqualTo(map)
    }

    @Test
    fun `an app that is seen while the deck moves apps hides it at once, also through a moment that is unknown`() {
        val seen = LastSeen()
        val moving = mapOf("map" to cell)
        seen.look(screen(), moving = true, now = 0)
        for (app in listOf("settings" to HideReason.OTHER_APP, PROJECTIONS.first() to HideReason.PROJECTION)) {
            val now = seen.look(screen(AppWindow(app.first, all)), moving = true, now = 250)
            assertThat(reason(screen = now, arranging = moving)).isEqualTo(app.second)
            assertThat(reason(screen = seen.look(null, moving = true, now = 500), arranging = moving)).isEqualTo(app.second)
        }
    }

    @Test
    fun `an unknown screen hides the deck at once when it moves nothing, and a move that starts then does not bring it back`() {
        val seen = LastSeen()
        seen.look(screen(), moving = false, now = 0)
        assertThat(seen.look(null, moving = false, now = 250)).isNull()
        assertThat(seen.look(null, moving = true, now = 500)).isNull()
    }

    @Test
    fun `the question about an update hides the deck before it is seen, while it is there, and no longer than that`() {
        val question = Question()
        val dialog = AppWindow("installer", PxRect(300, 200, 900, 600))
        fun reason(now: Long, vararg apps: AppWindow) =
            reason(screen = screen(*apps), ownPage = question.isInFront(apps.toList(), now))
        // Nobody has asked: a dialog in the cell is the app's.
        assertThat(reason(0, dialog)).isNull()
        question.asked("installer", now = 1_000)
        // Under a page of ours it would not be in the list.
        assertThat(reason(1_000)).isEqualTo(HideReason.OWN_PAGE)
        assertThat(reason(60_000, dialog, AppWindow("map", cell))).isEqualTo(HideReason.OWN_PAGE)
        assertThat(reason(60_250, AppWindow("map", cell))).isNull()
        question.asked("installer", now = 70_000)
        question.answered()
        assertThat(reason(70_250, AppWindow("map", cell))).isNull()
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
    fun `an app of the deck whose placing was cut short does not hide it, one over the whole screen and any other app do`() {
        val cells = mapOf("map" to cell, "video" to below)
        fun late(vararg w: AppWindow) = reason(screen = screen(*w), placed = w.toList().cutShort(cells, setOf("video"), all))
        assertThat(late(AppWindow("map", cell))).isNull()
        assertThat(late(AppWindow(null, below))).isNull()
        assertThat(late(AppWindow("map", PxRect(812, 192, 1418, 631)))).isNull()
        assertThat(late(AppWindow("map", all))).isEqualTo(HideReason.OTHER_APP)
        assertThat(late(AppWindow(null, all))).isEqualTo(HideReason.OTHER_APP)
        // Also in a window smaller than the screen: another layout's app, one opened over the whole screen, a phone's projection.
        val short = all.copy(bottom = all.bottom - 60)
        assertThat(late(AppWindow("phone", cell))).isEqualTo(HideReason.OTHER_APP)
        assertThat(late(AppWindow("video", short))).isEqualTo(HideReason.OTHER_APP)
        PROJECTIONS.forEach {
            val phone = AppWindow(it, short)
            val placed = listOf(phone).cutShort(mapOf(it to cell), emptySet(), all)
            assertThat(reason(screen = screen(phone), placed = placed)).isEqualTo(HideReason.PROJECTION)
        }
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
