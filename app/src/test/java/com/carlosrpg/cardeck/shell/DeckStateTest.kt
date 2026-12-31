package com.carlosrpg.cardeck.shell

import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.isMoving
import com.carlosrpg.cardeck.editor.Hint
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DragKind
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Layout
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.Refusal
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

    /** Without the apps that the dock still offers. */
    private fun DeckState.still() = copy(loose = emptyList())

    private val edited = start.after(DeckEvent.EditLayout(0, "Meu Duo"))
    private val changed = edited.after(DeckEvent.Edit { it.remove(it.draft.cards.keys.last()) })

    @Test
    fun `saving an edited preset puts the user's own in its place and shows it`() {
        val from = start.after(DeckEvent.ShowLayout(2), DeckEvent.EditLayout(0, "Meu Duo"))
        val saved = from.after(DeckEvent.Edit { it.remove(it.draft.cards.keys.last()) }, DeckEvent.EndEdit(save = true))
        assertThat(saved.editor).isNull()
        assertThat(saved.page).isNull()
        assertThat(saved.config.selected).isEqualTo(0)
        assertThat(saved.config.currentLayout.name).isEqualTo("Meu Duo")
        assertThat(saved.config.currentLayout.portrait).hasSize(Preset.DUO.layout.portrait.size - 1)
        assertThat(saved.config.currentLayout.landscape).isEqualTo(Preset.DUO.layout.landscape)
    }

    @Test
    fun `with changes everything that shows something else asks first, and then does it`() {
        for (event in listOf(DeckEvent.Home, DeckEvent.Turn(1), DeckEvent.Toggle(Page.TRIPS), DeckEvent.OpenApp(files))) {
            val asked = changed.after(event)
            assertThat(asked.leaving).isEqualTo(event)
            assertThat(asked.editor).isEqualTo(changed.editor)
            assertThat(asked.after(DeckEvent.Stay)).isEqualTo(changed)
            assertThat(asked.after(DeckEvent.EndEdit(save = false))).isEqualTo(start.after(event))
            assertThat(edited.after(event)).isEqualTo(start.after(event))
            val saved = asked.after(DeckEvent.EndEdit(save = true))
            assertThat(saved.config.layouts).hasSize(1)
            assertThat(saved.leaving).isNull()
        }
    }

    @Test
    fun `in place of an app that did not open another one can always be chosen`() {
        fun DeckState.chosen(app: String, card: AppCardId?) = after(*otherApp(app, card, "Vídeo").toTypedArray())
        val card = AppCardId.NAV
        assertThat(start.config.appCard(card)!!.apps).containsAtLeast(waze, maps)
        assertThat(start.chosen(waze, card).sheet).isEqualTo(Sheet.Switcher(card))
        val alone = start.copy(installed = setOf(waze)).chosen(waze, card)
        assertThat(alone.page).isEqualTo(Page.SETTINGS)
        assertThat(alone.form?.id).isEqualTo(card.id)
        assertThat(start.after(DeckEvent.OpenApp(files)).chosen(files, null).page).isEqualTo(Page.APPS)
    }

    @Test
    fun `Back leaves the editor step by step, to the page it was opened on`() {
        val settings = start.after(DeckEvent.Open(Page.SETTINGS, "RAIL"))
        val open = settings.after(
            DeckEvent.EditLayout(1, "Meu"), DeckEvent.Edit { it.remove(it.draft.cards.keys.last()).copy(adding = true) },
        )
        val bare = open.after(DeckEvent.Back)
        assertThat(bare.editor!!.adding).isFalse()
        val asked = bare.after(DeckEvent.Back)
        assertThat(asked.leaving).isEqualTo(DeckEvent.Back)
        assertThat(asked.after(DeckEvent.Back)).isEqualTo(bare)
        assertThat(asked.after(DeckEvent.EndEdit(save = false))).isEqualTo(settings)
        // The tabs are beside each other: Back closes the page.
        assertThat(settings.after(DeckEvent.Back)).isEqualTo(start)
    }

    @Test
    fun `an orientation without cards cannot be saved, and the draft stays`() {
        val none = edited.after(DeckEvent.Edit { e -> e.draft.cards.keys.fold(e) { all, id -> all.remove(id) } })
        val refused = none.after(DeckEvent.EndEdit(save = true))
        assertThat(refused.config).isEqualTo(start.config)
        assertThat(refused.editor!!.draft).isEqualTo(none.editor!!.draft)
        assertThat(refused.editor.hint).isEqualTo(Hint.Refused(Refusal.EMPTY_LAYOUT))
    }

    @Test
    fun `turning the screen in the middle of a drag puts the card back and shows the other orientation`() {
        val held = edited.after(DeckEvent.Edit { it.down(it.draft.cards.keys.first(), DragKind.MOVE, 0f, 0f).move(3f, 3f) })
        val turned = held.after(DeckEvent.Turned(Grid.LANDSCAPE))
        assertThat(turned.editor!!.grid).isEqualTo(Grid.LANDSCAPE)
        assertThat(turned.editor.isChanged).isFalse()
    }

    @Test
    fun `an app card made in the editor goes into the layout`() {
        val made = edited.after(DeckEvent.Edit { it.remove(AppCardId.NAV) }, DeckEvent.SaveAppCard(null, "Arquivos", listOf(files)))
        val id = AppCardId(made.config.appCards.last().id)
        assertThat(made.editor!!.draft.cards).containsKey(id)
        assertThat(made.after(DeckEvent.SaveAppCard(null, "Nada", emptyList()))).isEqualTo(made)
    }

    @Test
    fun `Back closes a question or a form over the settings, and only then the settings`() {
        val settings = start.after(DeckEvent.Open(Page.SETTINGS, "LAYOUTS"))
        val asked = settings.after(DeckEvent.Question(Ask.Restore))
        assertThat(asked.after(DeckEvent.Back)).isEqualTo(settings)
        assertThat(asked.after(DeckEvent.Back, DeckEvent.Back)).isEqualTo(start)
        assertThat(asked.after(DeckEvent.Home)).isEqualTo(start)
        assertThat(settings.after(DeckEvent.OpenForm(null, ""), DeckEvent.Back)).isEqualTo(settings)
    }

    @Test
    fun `a form with changes asks before anything drops them`() {
        val settings = start.after(DeckEvent.Open(Page.SETTINGS, "LAYOUTS"))
        val filled = settings.after(DeckEvent.OpenForm(null, ""), DeckEvent.Fill("Meus", listOf(files)))
        assertThat(filled.after(DeckEvent.Fill("", emptyList()), DeckEvent.Back)).isEqualTo(settings)
        for (event in listOf(DeckEvent.Back, DeckEvent.Home, DeckEvent.Toggle(Page.TRIPS))) {
            val asked = filled.after(event)
            assertThat(asked.form).isEqualTo(filled.form)
            assertThat(asked.after(DeckEvent.Stay)).isEqualTo(filled)
            assertThat(asked.after(DeckEvent.Back)).isEqualTo(filled)
            assertThat(asked.after(DeckEvent.DropForm)).isEqualTo(settings.after(event).takeIf { event != DeckEvent.Back } ?: settings)
        }
        val saved = filled.after(DeckEvent.SaveAppCard(null, "Meus", listOf(files)))
        assertThat(saved.form).isNull()
        assertThat(saved.page).isEqualTo(Page.SETTINGS)
    }

    @Test
    fun `a new name of a layout asks before anything drops it`() {
        val settings = start.after(DeckEvent.Open(Page.SETTINGS, "LAYOUTS"))
        val ask = Ask.Rename(Layout("u1", "Meu", emptyMap(), emptyMap()))
        val opened = settings.after(DeckEvent.Question(ask))
        val typed = opened.after(DeckEvent.Question(ask.copy(name = "Outro")))
        assertThat(opened.after(DeckEvent.Back)).isEqualTo(settings)
        assertThat(typed.differsInDraft(opened)).isTrue()
        assertThat(opened.differsInDraft(settings)).isFalse()
        for (event in listOf(DeckEvent.Back, DeckEvent.Home)) {
            val asked = typed.after(event)
            assertThat(asked.ask).isEqualTo(typed.ask)
            assertThat(asked.after(DeckEvent.Stay)).isEqualTo(typed)
            assertThat(asked.after(DeckEvent.Back)).isEqualTo(typed)
            assertThat(asked.after(DeckEvent.DropForm)).isEqualTo(if (event == DeckEvent.Home) start else settings)
        }
    }

    @Test
    fun `typing under the question about leaving a form is going on`() {
        val opened = changed.after(DeckEvent.OpenForm(null, ""))
        val asked = opened.after(DeckEvent.Fill("M", emptyList()), DeckEvent.Home)
        assertThat(asked.after(DeckEvent.Fill("", emptyList()))).isEqualTo(opened)
    }

    @Test
    fun `a form over the editor closes before it, and both ask for their own changes`() {
        assertThat(edited.after(DeckEvent.OpenForm(null, ""), DeckEvent.Back)).isEqualTo(edited)
        val filled = changed.after(DeckEvent.OpenForm(null, ""), DeckEvent.Fill("Meus", listOf(files)))
        val home = filled.after(DeckEvent.Home, DeckEvent.DropForm)
        assertThat(home).isEqualTo(changed.copy(leaving = DeckEvent.Home))
        assertThat(home.after(DeckEvent.EndEdit(save = false))).isEqualTo(start)
    }

    @Test
    fun `an app card is deleted only after the question, and not one that undo would bring back`() {
        val made = start.after(DeckEvent.SaveAppCard(null, "Meus", listOf(files)))
        val card = AppCardId(made.config.appCards.last().id)
        val asked = made.after(DeckEvent.OpenForm(card.id, "Meus"), DeckEvent.Question(Ask.DeleteCard(card)))
        assertThat(asked.after(DeckEvent.Back).form).isNotNull()
        assertThat(asked.after(DeckEvent.DeleteAppCard(card))).isEqualTo(start)
        val used = made.after(DeckEvent.EditLayout(0, "Meu"), DeckEvent.Edit { it.remove(AppCardId.NAV).add(card).remove(card) })
        assertThat(used.after(DeckEvent.DeleteAppCard(card))).isEqualTo(used)
    }

    @Test
    fun `Back goes through the first run one step at a time`() {
        var s = start.after(DeckEvent.Open(Page.WELCOME, "VIDEO"))
        for (step in listOf("PERMISSIONS", "LAYOUT", "LOOK")) {
            s = s.after(DeckEvent.Back)
            assertThat(s.detail).isEqualTo(step)
        }
        assertThat(s.after(DeckEvent.Back)).isEqualTo(start)
        assertThat(start.after(DeckEvent.Open(Page.WELCOME, null), DeckEvent.Back)).isEqualTo(start)
    }

    @Test
    fun `Back from the favourites goes to the tab they were opened on`() {
        val tab = start.after(DeckEvent.Open(Page.SETTINGS, "RAIL"))
        assertThat(tab.after(DeckEvent.Open(Page.FAVOURITES, "RAIL"), DeckEvent.Back)).isEqualTo(tab)
        assertThat(start.after(DeckEvent.Toggle(Page.FAVOURITES), DeckEvent.Back)).isEqualTo(start)
    }

    @Test
    fun `no layout is opened for editing while the car moves, and discarding brings back what was there`() {
        val moving = start.after(DeckEvent.Moving(true))
        assertThat(moving.after(DeckEvent.EditLayout(0, "Meu"))).isEqualTo(moving)
        val centre = start.after(DeckEvent.OpenApp(files))
        assertThat(centre.after(DeckEvent.EditLayout(0, "Meu"), DeckEvent.Back)).isEqualTo(centre)
    }

    @Test
    fun `typing in a form draws nothing again`() {
        val form = start.after(DeckEvent.Open(Page.SETTINGS, null), DeckEvent.OpenForm(null, ""))
        assertThat(form.after(DeckEvent.Fill("M", emptyList())).differsInDraft(form)).isTrue()
        assertThat(form.differsInDraft(form.copy(form = null))).isFalse()
    }

    @Test
    fun `only a change of the editor draws nothing again`() {
        assertThat(changed.differsInDraft(edited)).isTrue()
        assertThat(edited.differsInDraft(start)).isFalse()
        assertThat(changed.copy(moving = true).differsInDraft(edited)).isFalse()
    }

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
        assertThat(busy.after(DeckEvent.Home).still()).isEqualTo(start)
        // The app is the last place: before it comes the last layout.
        assertThat(busy.after(DeckEvent.Turn(-1)).still()).isEqualTo(start.after(DeckEvent.ShowLayout(2)))
        assertThat(busy.after(DeckEvent.Turn(1))).isEqualTo(start.after(DeckEvent.OpenApp(files)))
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
        assertThat(open.after(DeckEvent.LeaveCentre).still()).isEqualTo(start)
    }

    @Test
    fun `the arrows stop at both ends, after the layouts and the apps that are open outside them`() {
        fun DeckState.at() = centre ?: config.currentLayout.id
        assertThat(start.stops).isEqualTo(3)
        assertThat(start.after(DeckEvent.Turn(-1))).isEqualTo(start)
        val last = start.after(DeckEvent.Turn(1), DeckEvent.Turn(1))
        assertThat(last.at()).isEqualTo("painel")
        assertThat(last.after(DeckEvent.Turn(1))).isEqualTo(last)

        val open = start.after(DeckEvent.OpenApp(files))
        assertThat(open.stop to open.stops).isEqualTo(3 to 4)
        assertThat(open.after(DeckEvent.Turn(1))).isEqualTo(open)
        assertThat(open.after(DeckEvent.Turn(-1)).at()).isEqualTo("painel")
        assertThat(open.after(DeckEvent.Turn(-1), DeckEvent.Turn(1))).isEqualTo(open.after(DeckEvent.ShowLayout(2), DeckEvent.OpenApp(files)))
        // It is offered until it ends or is closed.
        val home = open.after(DeckEvent.Home)
        assertThat(home.outside).containsExactly(files)
        assertThat(home.after(DeckEvent.Ended(setOf(files)))).isEqualTo(start)
        assertThat(home.after(DeckEvent.Closed(setOf(files))).stops).isEqualTo(3)
        assertThat(open.after(DeckEvent.Ended(setOf(files)))).isEqualTo(open)
        // One that a layout shows is outside only while it is over the centre.
        val map = start.after(DeckEvent.OpenApp(waze))
        assertThat(map.stop to map.stops).isEqualTo(3 to 4)
        assertThat(map.after(DeckEvent.Home).stops).isEqualTo(3)
        // Never more than the dock has space for, and always the one on the screen.
        val many = (1..9).fold(start) { s, i -> s.after(DeckEvent.Installed(s.installed + "app$i"), DeckEvent.OpenApp("app$i")) }
        assertThat(many.stop to many.stops).isEqualTo(7 to 8)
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

        val again = quiet.after(DeckEvent.AskVideo)
        assertThat(again.warning).isTrue()
        assertThat(again.after(DeckEvent.Video(VideoAnswer.KEEP, silent = false)).isQuiet(youtube)).isFalse()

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
    fun `Back closes a question about the trips before the trip or the page, and going elsewhere clears it`() {
        val list = start.after(DeckEvent.Open(Page.TRIPS, null))
        val trip = start.after(DeckEvent.Open(Page.TRIPS, "1"))
        for ((page, ask) in listOf(list to Ask.ClearTrips, trip to Ask.DeleteTrip("1"))) {
            val asked = page.after(DeckEvent.Question(ask))
            assertThat(asked.ask).isEqualTo(ask)
            assertThat(asked.after(DeckEvent.Back)).isEqualTo(page)
            val others = listOf(DeckEvent.Open(Page.TRIPS, null), DeckEvent.Open(Page.TRIPS, "2"), DeckEvent.Toggle(Page.MESSAGES))
            for (event in others + DeckEvent.Home) {
                assertThat(asked.after(event)).isEqualTo(page.after(event))
            }
        }
    }

    @Test
    fun `when the panes are taken away the voice sheet does not come back to listen, and another sheet does`() {
        val s = start
        assertThat(s.after(DeckEvent.ToggleSheet(Sheet.Voice)).after(DeckEvent.PanesGone).sheet).isNull()
        assertThat(s.after(DeckEvent.ToggleSheet(Sheet.Rail)).after(DeckEvent.PanesGone).sheet).isEqualTo(Sheet.Rail)
    }

    @Test
    fun `the rail's sheet closes when the rail is shown for good`() {
        fun rail(shown: Boolean) = DeckEvent.Configure { it.copy(showRail = shown) }
        val open = start.after(rail(false), DeckEvent.ToggleSheet(Sheet.Rail))
        assertThat(open.after(DeckEvent.Configure { it.copy(answerHome = false) }).sheet).isEqualTo(Sheet.Rail)
        assertThat(open.after(rail(true)).sheet).isNull()
    }

    /** What a visible button of each state sends; the rail and the dock are left out, because they may be hidden. */
    @Test
    fun `without Home and Back on the rail everything has its own way back to the layout`() {
        val pages = Page.entries.map { DeckEvent.Open(it, null) } + DeckEvent.Open(Page.MESSAGES, "ana") + DeckEvent.Open(Page.TRIPS, "1") +
            DeckEvent.Open(Page.FAVOURITES, "RAIL") + DeckEvent.Open(Page.WELCOME, "VIDEO") + DeckEvent.Open(Page.SETTINGS, "RAIL")
        for (page in pages) {
            var s = start.after(page)
            // The way out of the first run closes it; the others go one step back.
            repeat(3) { if (s.page != null) s = s.after(if (s.page == Page.WELCOME) DeckEvent.Home else DeckEvent.Back) }
            assertWithMessage("$page").that(s).isEqualTo(start)
        }
        val sheets = listOf(Sheet.Switcher(AppCardId.NAV), Sheet.Switcher(null), Sheet.Choice(BuiltinAction.AC), Sheet.Rail, Sheet.Voice)
        for (sheet in sheets) {
            assertWithMessage("$sheet").that(start.after(DeckEvent.ToggleSheet(sheet), DeckEvent.CloseSheet)).isEqualTo(start)
        }
        for (over in listOf(DeckEvent.OpenApp(files), DeckEvent.Zoom(AppCardId.VIDEO))) {
            val s = start.after(over)
            assertWithMessage("$over").that(s).isNotEqualTo(start)
            // The header, then the name and the arrows in the dock.
            assertWithMessage("$over").that(s.after(DeckEvent.LeaveCentre).still()).isEqualTo(start)
            assertWithMessage("$over").that(s.after(DeckEvent.Home).still()).isEqualTo(start)
            assertWithMessage("$over").that(s.after(DeckEvent.ShowLayout(0)).still()).isEqualTo(start)
        }
        assertThat(edited.after(DeckEvent.EndEdit(save = false))).isEqualTo(start)
    }

    @Test
    fun `an own layout is edited from the settings, and saving goes back there with the dock as it was`() {
        val settings = start.after(
            DeckEvent.Configure { it.duplicate("duo", "Meu") }, DeckEvent.ShowLayout(1), DeckEvent.Open(Page.SETTINGS, "LAYOUTS"),
        )
        val id = settings.config.layouts.single().id
        val edited = settings.after(DeckEvent.EditOwn(id), DeckEvent.Edit { it.remove(it.draft.cards.keys.last()) })
        assertThat(edited.after(DeckEvent.Back, DeckEvent.EndEdit(save = false))).isEqualTo(settings)
        val saved = edited.after(DeckEvent.EndEdit(save = true))
        assertThat(saved).isEqualTo(settings.copy(config = settings.config.copy(layouts = saved.config.layouts)))
        assertThat(saved.config.layouts.single().portrait).hasSize(Preset.DUO.layout.portrait.size - 1)
        // Saved on the way to somewhere else.
        val home = edited.after(DeckEvent.Home, DeckEvent.EndEdit(save = true))
        assertThat(home).isEqualTo(saved.after(DeckEvent.Home))

        val moving = settings.after(DeckEvent.Moving(true))
        assertThat(moving.after(DeckEvent.EditOwn(id))).isEqualTo(moving)
        assertThat(settings.after(DeckEvent.EditOwn("gone"))).isEqualTo(settings)
        assertThat(settings.after(DeckEvent.EditOwn("duo"))).isEqualTo(settings)
    }

    @Test
    fun `Back closes the question about the notifications before their page`() {
        val list = start.after(DeckEvent.Toggle(Page.NOTIFICATIONS))
        val asked = list.after(DeckEvent.Question(Ask.ClearAlerts(setOf("1"))))
        assertThat(asked.after(DeckEvent.Back)).isEqualTo(list)
        assertThat(asked.after(DeckEvent.Home)).isEqualTo(start)
    }

    @Test
    fun `an update is offered only over the bare cards of a car that stands, and goes when it moves`() {
        val offer = DeckEvent.OfferUpdate("0.3.0")
        val offered = start.after(offer)
        assertThat(offered.sheet).isEqualTo(Sheet.Update("0.3.0"))
        assertThat(offered.after(DeckEvent.Back)).isEqualTo(start)
        assertThat(offered.after(DeckEvent.Moving(true)).sheet).isNull()
        val busy = listOf(
            start.after(DeckEvent.Moving(true)), start.after(DeckEvent.Toggle(Page.TRIPS)), start.after(DeckEvent.ToggleSheet(Sheet.Voice)),
            start.after(DeckEvent.AskFullScreen(youtube)), edited,
        )
        busy.forEach { assertThat(it.after(offer)).isEqualTo(it) }
    }
}
