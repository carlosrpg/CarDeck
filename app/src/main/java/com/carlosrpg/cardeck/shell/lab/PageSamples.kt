package com.carlosrpg.cardeck.shell.lab

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.MockCar
import com.carlosrpg.cardeck.cluster.ClusterPage
import com.carlosrpg.cardeck.editor.EditBar
import com.carlosrpg.cardeck.editor.Editor
import com.carlosrpg.cardeck.editor.EditorPage
import com.carlosrpg.cardeck.editor.Hint
import com.carlosrpg.cardeck.messages.Answer
import com.carlosrpg.cardeck.messages.MessagesPage
import com.carlosrpg.cardeck.messages.MessagesState
import com.carlosrpg.cardeck.messages.Step
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DragKind
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Drop
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.Refusal
import com.carlosrpg.cardeck.notifications.Alerts
import com.carlosrpg.cardeck.notifications.AlertsPage
import com.carlosrpg.cardeck.notifications.AlertsState
import com.carlosrpg.cardeck.settings.SettingsPage
import com.carlosrpg.cardeck.settings.SettingsTab
import com.carlosrpg.cardeck.settings.WelcomePage
import com.carlosrpg.cardeck.settings.WelcomeStep
import com.carlosrpg.cardeck.shell.Ask
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.shell.on
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.LocalDriver
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.trip.Trips
import com.carlosrpg.cardeck.trip.TripsPage
import com.carlosrpg.cardeck.trip.TripsState
import com.carlosrpg.cardeck.voice.VoiceSheet
import com.carlosrpg.cardeck.voice.VoiceState

private val PAGES = listOf(Page.NOTIFICATIONS, Page.MESSAGES, Page.TRIPS, Page.CLUSTER)
private val NAMES = listOf(
    R.string.card_notifications, R.string.card_messages, R.string.trips_title, R.string.quick_cluster, R.string.quick_voice,
    R.string.rail_settings, R.string.gallery_welcome, R.string.gallery_editor,
)

/** The pages as large as on the car's screen, held so or turned, with what they do; below, the states that a tap does not reach. */
@Composable
internal fun PageSamples(grid: Grid, start: Start) {
    val scope = rememberCoroutineScope()
    val installed = LocalContext.current.deck.apps.installed
    var page by rememberSaveable { mutableIntStateOf(start.page) }
    var content by rememberSaveable { mutableIntStateOf(start.content) }
    var moving by rememberSaveable { mutableStateOf(start.moving) }
    var right by rememberSaveable { mutableStateOf(start.right) }
    val size = if (grid == Grid.PORTRAIT) Modifier.size(769.dp, 1022.dp) else Modifier.size(1069.dp, 722.dp)
    val side = if (right) DriverSide.RIGHT else DriverSide.LEFT

    /** A page of its own, on which one can go on to a detail and back. */
    @Composable
    fun Sample(which: Page, detail: String? = null, feeds: Feeds, start: DeckConfig = DeckConfig()) {
        var open by remember { mutableStateOf(detail) }
        var ask by remember { mutableStateOf<Ask?>(null) }
        var config by remember { mutableStateOf(start) }
        val actions = remember(moving, side) {
            val car = CarRepository(MockCar().apply { if (moving) setSpeed(62) }, scope, { if (moving) Gear.D else Gear.P })
            SampleActions(car, installed, feeds, scope, { side }, go = { to, id ->
                if (to == which) {
                    open = id
                    ask = null
                }
            })
        }
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Box(size) {
                when (which) {
                    Page.NOTIFICATIONS -> AlertsPage(actions, ask) { if (it is DeckEvent.Question) ask = it.ask }
                    Page.MESSAGES -> MessagesPage(actions, open)
                    Page.TRIPS -> TripsPage(actions, open, ask) { if (it is DeckEvent.Question) ask = it.ask }
                    else -> ClusterPage(config, actions) { config = it(config) }
                }
            }
        }
    }

    CompositionLocalProvider(LocalDriver provides side) { LazyColumn(
        state = rememberLazyListState(start.item), contentPadding = PaddingValues(bottom = 14.dp),
        verticalArrangement = spacedBy(Space.gap),
    ) {
        items(NAMES.chunked(4).withIndex().toList()) { (row, four) ->
            val names = NAMES.map { stringResource(it) }
            Segments(four.map { stringResource(it) }, page - row * 4, alike = names) { page = row * 4 + it }
        }
        if (page < 4) item {
            val contents = listOf(R.string.gallery_full, R.string.gallery_empty, R.string.gallery_unavailable)
            Segments(contents.map { stringResource(it) }, content) {
                content = it
            }
        }
        item { ToggleRow(stringResource(R.string.gallery_moving), moving, filled = true) { moving = it } }
        item { ToggleRow(stringResource(R.string.driver_right), right, filled = true) { right = it } }
        val which = PAGES.getOrNull(page)
        val driver = DeckState(DeckConfig(driverSide = side), installed.value.map { it.packageName }.toSet(), grid)
        when (page) {
            5 -> {
                val settings = driver.copy(page = Page.SETTINGS, moving = moving)
                items(SettingsTab.entries) { DeckSample(settings.copy(detail = it.name), moving) }
                items(questions(settings)) { DeckSample(it, moving) }
            }
            6 -> items(WelcomeStep.entries) { DeckSample(driver.copy(page = Page.WELCOME, detail = it.name), moving) }
            7 -> items(editors(driver)) { DeckSample(it, moving) }
        }
        if (page > 4) return@LazyColumn
        if (which == null) {
            items(VOICE) { VoiceSheet(it, Modifier.width(if (grid == Grid.PORTRAIT) 769.dp else 1069.dp), {}, {}, {}) {} }
            return@LazyColumn
        }
        item("$page $content") {
            Sample(which, feeds = remember {
                when (content) {
                    0 -> Feeds()
                    1 -> Feeds(
                        alerts = Alerts(AlertsState(ready = true)), trips = Trips(TripsState(ready = true)),
                        messages = MessagesState(ready = true),
                    )
                    else -> Feeds(alerts = Alerts(), trips = Trips(), messages = MessagesState())
                }
            })
        }
        if (which == Page.NOTIFICATIONS && content == 1) {
            item("no access") { Sample(which, feeds = remember { Feeds(access = false, alerts = Alerts(AlertsState(ready = true))) }) }
        }
        if (content != 0) return@LazyColumn
        if (which == Page.MESSAGES) {
            item("chat") { Sample(which, "familia", remember { Feeds() }) }
            item("unsure") { Sample(which, "ana", remember { Feeds(messages = sampleMessages().copy(unsure = mapOf("ana" to DICTATED))) }) }
            items(STEPS) { step ->
                Sample(which, "ana", remember { Feeds(messages = sampleMessages().copy(answer = Answer("ana", step))) })
            }
        }
        if (which == Page.TRIPS) item("trip") { Sample(which, "5", remember { Feeds() }) }
        if (which == Page.CLUSTER) items(ClusterView.entries.drop(1)) {
            Sample(which, feeds = remember { Feeds() }, start = DeckConfig(cluster = it))
        }
    } }
}

/** The settings, the first run and the editor over a deck of their own: everything on them works, and none of it is kept. */
@Composable
private fun DeckSample(start: DeckState, moving: Boolean) {
    var state by remember(start) { mutableStateOf(start) }
    val send: (DeckEvent) -> Unit = { state = state.on(it).state }
    val scope = rememberCoroutineScope()
    val installed = LocalContext.current.deck.apps.installed
    val actions = remember(moving, start) {
        val car = CarRepository(MockCar().apply { if (moving) setSpeed(62) }, scope, { if (moving) Gear.D else Gear.P })
        SampleActions(car, installed, Feeds(), scope, { start.config.driverSide })
    }
    val portrait = start.grid == Grid.PORTRAIT
    val editor = state.editor
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Box(if (portrait) Modifier.size(769.dp, 1022.dp) else Modifier.size(1069.dp, 722.dp)) {
            when {
                editor != null -> EditorPage(state, editor, actions, 0.dp, send)
                state.page == Page.SETTINGS -> SettingsPage(state, installed, 0.dp, send, {}, {}, {}, {})
                state.page == Page.WELCOME -> WelcomePage(state, send)
                // Closed, or gone to a page that is not part of this.
                else -> BigButton(stringResource(R.string.try_again)) { state = start }
            }
        }
        if (editor != null) Box(Modifier.size(if (portrait) 900.dp else 1200.dp, 122.dp)) { EditBar(state, editor, send) {} }
    }
}

/** At rest, then with a finger on a card for each thing that letting go can do, and what comes over it. */
private fun editors(state: DeckState): List<DeckState> {
    val config = state.config
    val plain = Editor.of(config, 0, state.grid, "Meu", blank = false)
    val cards = plain.draft.cards.mapValues { (_, r) -> r.col - .5f to r.row - .5f }
    val drags = cards.flatMap { (id, a) ->
        cards.values.map { b -> plain.down(id, DragKind.MOVE, a.first, a.second).move(b.first, b.second) }
    }
    val without = plain.remove(plain.draft.cards.keys.last())
    val all = listOf(plain, without) + Drop.entries.mapNotNull { drop -> drags.find { it.draft.drop == drop } } + listOf(
        plain.turn(config, state.grid.other), plain.copy(hint = Hint.Refused(Refusal.NO_FREE_SPACE)), without.copy(adding = true),
        plain.copy(adding = true),
        Editor.of(config, 0, state.grid, "Meu", blank = true).copy(adding = false),
    )
    return all.map { state.copy(editor = it) } + state.copy(editor = without, leaving = DeckEvent.Home) +
        listOf(state.on(DeckEvent.OpenForm(null, "")), state.on(DeckEvent.OpenForm(AppCardId.NAV.id, "Mapas")))
            .map { it.state.copy(editor = plain) }
}

/** What comes over the settings. */
private fun questions(state: DeckState): List<DeckState> {
    val config = state.config.duplicate(Preset.DUO.id, "Meu Duo").saveAppCard(null, "Conversas", listOf("com.example.chat")).value
    val mine = config.layouts.first()
    val card = AppCardId(config.appCards.last().id)
    val form = state.copy(config = config).on(DeckEvent.OpenForm(card.id, "Conversas")).state
    return listOf(Ask.Rename(mine), Ask.Delete(mine), Ask.Restore).map { state.copy(config = config, ask = it) } +
        form + form.copy(ask = Ask.DeleteCard(card)) +
        form.on(DeckEvent.Fill("Conversas e chamadas", emptyList())).state.copy(leaving = DeckEvent.Back)
}

private val STEPS = listOf(Step.Listening, Step.Draft(DICTATED), Step.Sending(DICTATED), Step.Sent, Step.Failed(DICTATED))

private val VOICE = sampleVoice.let { (question, answer) ->
    listOf(
        VoiceState.Idle, VoiceState.Listening(), VoiceState.Listening(question), VoiceState.Working(question),
        VoiceState.Answer(question, answer), VoiceState.Trouble(R.string.talk_ear_failed), VoiceState.Trouble(R.string.talk_no_ear),
    )
}
