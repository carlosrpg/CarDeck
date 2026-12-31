package com.carlosrpg.cardeck.shell

import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.isMoving
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Preset
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class DeckStateTest {
    private val waze = "com.waze"
    private val maps = "com.google.android.apps.maps"
    private val youtube = "com.google.android.youtube"
    private val files = "com.example.files"
    private val start = DeckState(installed = setOf(waze, maps, youtube, files))

    private fun DeckState.after(vararg events: DeckEvent) = events.fold(this) { s, e -> s.on(e).state }

    @Test
    fun `a layout shows one window for each app card`() {
        assertThat(start.config.currentLayout.id).isEqualTo("duo")
        assertThat(start.windows.keys).containsExactly(waze, youtube)
    }

    @Test
    fun `when two cards want the same app the first in reading order keeps it, and the other takes its next one`() {
        val config = start.config.saveAppCard(AppCardId.VIDEO.id, "", listOf(waze, youtube)).value
        assertThat(config.appCard(AppCardId.VIDEO)?.chosen).isAnyOf(null, waze)
        val state = start.copy(config = config)
        val first = state.spots.filter { it.card is AppCardId }
        assertThat(first.map { it.app }).containsExactly(waze, youtube).inOrder()
        val second = first[1].card as AppCardId
        assertThat(state.canShow(second, waze)).isFalse()
        assertThat(state.after(DeckEvent.Choose(second, waze))).isEqualTo(state)
        // With nothing else to show, the card stays empty.
        val alone = state.after(DeckEvent.Installed(setOf(waze)))
        assertThat(alone.spots.find { it.card == second }?.app).isNull()
        assertThat(alone.windows.keys).containsExactly(waze)
    }

    @Test
    fun `an app is chosen for its card, and one that is not installed cannot be`() {
        val chosen = start.after(DeckEvent.ToggleSheet(Sheet.Switcher(AppCardId.NAV)), DeckEvent.Choose(AppCardId.NAV, maps))
        assertThat(chosen.windows.keys).containsExactly(maps, youtube)
        assertThat(chosen.sheet).isNull()
        assertThat(start.after(DeckEvent.Choose(AppCardId.NAV, "com.carlosrpg.waze"))).isEqualTo(start)
    }

    @Test
    fun `Back closes the topmost thing first, and is the app's when nothing is open`() {
        var s = start.after(DeckEvent.Zoom(AppCardId.VIDEO), DeckEvent.Toggle(Page.SETTINGS), DeckEvent.ToggleSheet(Sheet.Rail))
        s = s.on(DeckEvent.Back).also { assertThat(it.back).isFalse() }.state
        assertThat(s.sheet).isNull()
        assertThat(s.page).isEqualTo(Page.SETTINGS)
        s = s.on(DeckEvent.Back).also { assertThat(it.back).isFalse() }.state
        assertThat(s.page).isNull()
        // The app over the centre may have something to go back to: that is for the service to see.
        assertThat(s.on(DeckEvent.Back)).isEqualTo(Step(s, back = true))
        assertThat(s.zoom).isEqualTo(AppCardId.VIDEO)
    }

    @Test
    fun `Back answers the warning with the sound only, before a sheet under it`() {
        val s = start.after(DeckEvent.ToggleSheet(Sheet.Rail), DeckEvent.Moving(true))
        assertThat(s.warning).isTrue()
        val answered = s.on(DeckEvent.Back)
        assertThat(answered.back).isFalse()
        assertThat(answered.state.video).isEqualTo(VideoAnswer.AUDIO)
        assertThat(answered.state.sheet).isEqualTo(Sheet.Rail)
    }

    @Test
    fun `Home and the arrows close everything over the layout`() {
        val busy = start.after(DeckEvent.OpenApp(files), DeckEvent.Toggle(Page.APPS), DeckEvent.ToggleSheet(Sheet.Rail))
        assertThat(busy.after(DeckEvent.Home)).isEqualTo(start)
        val turned = busy.after(DeckEvent.Turn(1))
        assertThat(turned).isEqualTo(start.copy(config = start.config.turn(1)))
        assertThat(turned.after(DeckEvent.Turn(-1))).isEqualTo(start)
        assertThat(start.after(DeckEvent.ShowLayout(2)).config.currentLayout.id).isEqualTo("painel")
    }

    @Test
    fun `a page button toggles its page, and closes the sheet`() {
        val apps = start.after(DeckEvent.ToggleSheet(Sheet.Rail), DeckEvent.Toggle(Page.APPS))
        assertThat(apps.page).isEqualTo(Page.APPS)
        assertThat(apps.sheet).isNull()
        assertThat(apps.after(DeckEvent.Toggle(Page.SETTINGS)).page).isEqualTo(Page.SETTINGS)
        assertThat(apps.after(DeckEvent.Toggle(Page.APPS))).isEqualTo(start)
    }

    @Test
    fun `an app opened in the centre is alone, over the whole grid`() {
        val open = start.after(DeckEvent.Toggle(Page.APPS), DeckEvent.OpenApp(files))
        assertThat(open.page).isNull()
        assertThat(open.windows).containsExactly(files, Grid.PORTRAIT.whole)
        assertThat(open.after(DeckEvent.LeaveCentre)).isEqualTo(start)
    }

    @Test
    fun `a zoomed card is alone and comes back to its place`() {
        val zoomed = start.after(DeckEvent.Zoom(AppCardId.VIDEO))
        assertThat(zoomed.windows).containsExactly(youtube, Grid.PORTRAIT.whole)
        assertThat(zoomed.after(DeckEvent.Zoom(AppCardId.VIDEO))).isEqualTo(start)
    }

    @Test
    fun `an app the user closed does not come back by itself, until it is asked for`() {
        val closed = start.after(DeckEvent.Closed(setOf(waze)))
        assertThat(closed.windows.keys).containsExactly(youtube)
        // Its card does not take another app in the meantime.
        assertThat(closed.spots.find { it.card == AppCardId.NAV }?.app).isEqualTo(waze)
        assertThat(closed.after(DeckEvent.Turn(1), DeckEvent.Turn(-1)).windows.keys).doesNotContain(waze)
        assertThat(closed.after(DeckEvent.Reopen(waze))).isEqualTo(start)
        assertThat(closed.after(DeckEvent.Choose(AppCardId.NAV, waze)).windows.keys).contains(waze)
        assertThat(start.after(DeckEvent.OpenApp(files), DeckEvent.Closed(setOf(files))).centre).isNull()
    }

    @Test
    fun `the rail hides and shows with the configuration, and turning the screen closes a sheet`() {
        val hidden = start.after(DeckEvent.Configure { it.copy(showRail = false) }, DeckEvent.ToggleSheet(Sheet.Rail))
        assertThat(hidden.config.showRail).isFalse()
        assertThat(hidden.after(DeckEvent.Turned(Grid.LANDSCAPE)).sheet).isNull()
    }

    @Test
    fun `the video rule asks once for each drive, and only for a video that is on the screen`() {
        val moving = start.after(DeckEvent.Moving(true))
        assertThat(start.warning).isFalse()
        assertThat(moving.warning).isTrue()
        assertThat(moving.after(DeckEvent.Toggle(Page.APPS)).warning).isFalse()
        assertThat(moving.after(DeckEvent.OpenApp(files)).warning).isFalse()
        assertThat(moving.after(DeckEvent.Closed(setOf(youtube))).warning).isFalse()

        val quiet = moving.after(DeckEvent.Video(VideoAnswer.AUDIO, silent = false))
        assertThat(quiet.warning).isFalse()
        assertThat(quiet.isQuiet(youtube)).isTrue()
        assertThat(quiet.isQuiet(waze)).isFalse()
        val kept = moving.after(DeckEvent.Video(VideoAnswer.KEEP, silent = false))
        assertThat(kept.warning).isFalse()
        assertThat(kept.isQuiet(youtube)).isFalse()

        val stopped = quiet.after(DeckEvent.Moving(false))
        assertThat(stopped.isQuiet(youtube)).isFalse()
        assertThat(stopped.after(DeckEvent.Moving(true)).warning).isTrue()
    }

    @Test
    fun `not asking again lasts, with either answer`() {
        for (answer in VideoAnswer.entries) {
            val s = start.after(DeckEvent.Moving(true), DeckEvent.Video(answer, silent = true))
            assertThat(s.config.videoWarning).isFalse()
            assertThat(s.after(DeckEvent.Moving(false), DeckEvent.Moving(true)).warning).isFalse()
        }
    }

    @Test
    fun `unknown speed counts as moving, unless the car is in P`() {
        assertThat(isMoving(CarState())).isTrue()
        assertThat(isMoving(CarState(gear = Gear.P))).isFalse()
        assertThat(isMoving(CarState(gear = Gear.D))).isTrue()
        assertThat(isMoving(CarState(gear = Gear.D, speedKmh = 0))).isTrue()
        assertThat(isMoving(CarState(gear = Gear.D, speedKmh = 0, displaySpeedKmh = 0))).isFalse()
        assertThat(isMoving(CarState(gear = Gear.P, speedKmh = 5))).isTrue()
        // The GPS can only add to it.
        assertThat(isMoving(CarState(gear = Gear.D, displaySpeedKmh = 0, gpsSpeedKmh = 8))).isTrue()
        assertThat(isMoving(CarState(gear = Gear.D, gpsSpeedKmh = null))).isTrue()
    }

    @Test
    fun `every card of every preset is in the grid it was asked for, with its apps installed or not`() {
        for (preset in Preset.entries) for (grid in Grid.entries) for (apps in listOf(start.installed, emptySet())) {
            val config = DeckConfig(active = listOf(preset.id), selected = 0)
            val s = DeckState(config, apps).after(DeckEvent.Turned(grid))
            assertThat(s.spots.associate { it.card to it.cell }).isEqualTo(preset.layout[grid])
            s.spots.forEach { assertWithMessage("$preset $grid $it").that(it.cell.isInside(grid)).isTrue() }
            if (apps.isEmpty()) assertThat(s.windows).isEmpty()
        }
    }

    @Test
    fun `a video app over the whole screen asks first in motion, and not opening it leaves the cards alone`() {
        assertThat(start.mustAsk(youtube)).isFalse()
        val moving = start.after(DeckEvent.Moving(true), DeckEvent.Toggle(Page.APPS))
        assertThat(moving.mustAsk(files)).isFalse()
        assertThat(moving.mustAsk(youtube)).isTrue()
        // The picture cannot be covered there, so "only audio" is no answer.
        assertThat(moving.after(DeckEvent.Video(VideoAnswer.AUDIO, silent = false)).mustAsk(youtube)).isTrue()
        assertThat(moving.after(DeckEvent.Video(VideoAnswer.KEEP, silent = false)).mustAsk(youtube)).isFalse()

        val asked = moving.after(DeckEvent.AskFullScreen(youtube))
        assertThat(asked.warning).isTrue()
        assertThat(asked.after(DeckEvent.Back)).isEqualTo(moving)
        assertThat(asked.after(DeckEvent.Moving(false)).warning).isFalse()
        val kept = asked.after(DeckEvent.Video(VideoAnswer.KEEP, silent = false))
        assertThat(kept.warning).isFalse()
        assertThat(kept.video).isEqualTo(VideoAnswer.KEEP)
    }

    @Test
    fun `Back goes from a conversation to the list, then closes the page, and another page starts at its list`() {
        val chat = start.after(DeckEvent.Open(Page.MESSAGES, "ana"))
        val list = chat.after(DeckEvent.Back)
        assertThat(list).isEqualTo(start.after(DeckEvent.Open(Page.MESSAGES, null)))
        assertThat(list.after(DeckEvent.Back)).isEqualTo(start)
        assertThat(chat.after(DeckEvent.Toggle(Page.TRIPS)).detail).isNull()
        assertThat(chat.after(DeckEvent.Home)).isEqualTo(start)
    }

    @Test
    fun `the rail's sheet closes when the rail is shown for good`() {
        fun rail(shown: Boolean) = DeckEvent.Configure { it.copy(showRail = shown) }
        val open = start.after(rail(false), DeckEvent.ToggleSheet(Sheet.Rail))
        assertThat(open.after(DeckEvent.Configure { it.copy(answerHome = false) }).sheet).isEqualTo(Sheet.Rail)
        assertThat(open.after(rail(true)).sheet).isNull()
    }
}
