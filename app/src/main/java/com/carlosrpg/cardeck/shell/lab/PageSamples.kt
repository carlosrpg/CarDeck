package com.carlosrpg.cardeck.shell.lab

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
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
import com.carlosrpg.cardeck.messages.Answer
import com.carlosrpg.cardeck.messages.MessagesPage
import com.carlosrpg.cardeck.messages.MessagesState
import com.carlosrpg.cardeck.messages.Step
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.notifications.Alerts
import com.carlosrpg.cardeck.notifications.AlertsPage
import com.carlosrpg.cardeck.notifications.AlertsState
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.deck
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
)

/** The pages as large as on the car's screen, held so or turned, with what they do; below, the states that a tap does not reach. */
@Composable
internal fun PageSamples(grid: Grid) {
    val scope = rememberCoroutineScope()
    val installed = LocalContext.current.deck.apps.installed
    var page by rememberSaveable { mutableIntStateOf(0) }
    var content by rememberSaveable { mutableIntStateOf(0) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var right by rememberSaveable { mutableStateOf(false) }
    val size = if (grid == Grid.PORTRAIT) Modifier.size(769.dp, 1022.dp) else Modifier.size(1069.dp, 722.dp)
    val side = if (right) DriverSide.RIGHT else DriverSide.LEFT

    /** A page of its own, on which one can go on to a detail and back. */
    @Composable
    fun Sample(which: Page, detail: String? = null, feeds: Feeds, start: DeckConfig = DeckConfig()) {
        var open by remember { mutableStateOf(detail) }
        var config by remember { mutableStateOf(start) }
        val actions = remember(moving, side) {
            val car = CarRepository(MockCar().apply { if (moving) setSpeed(62) }, scope, { if (moving) Gear.D else Gear.P })
            SampleActions(car, installed, feeds, scope, { side }, go = { to, id -> if (to == which) open = id })
        }
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Box(size) {
                when (which) {
                    Page.NOTIFICATIONS -> AlertsPage(actions)
                    Page.MESSAGES -> MessagesPage(actions, open)
                    Page.TRIPS -> TripsPage(actions, open)
                    else -> ClusterPage(config, actions) { config = it(config) }
                }
            }
        }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 14.dp), verticalArrangement = spacedBy(Space.gap)) {
        item { Segments(NAMES.map { stringResource(it) }, page) { page = it } }
        item {
            val contents = listOf(R.string.gallery_full, R.string.gallery_empty, R.string.gallery_unavailable)
            Segments(contents.map { stringResource(it) }, content) {
                content = it
            }
        }
        item { ToggleRow(stringResource(R.string.gallery_moving), moving, filled = true) { moving = it } }
        item { ToggleRow(stringResource(R.string.driver_right), right, filled = true) { right = it } }
        val which = PAGES.getOrNull(page)
        if (which == null) {
            items(VOICE) { VoiceSheet(it, Modifier.width(if (grid == Grid.PORTRAIT) 769.dp else 1069.dp), {}, {}) {} }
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
        if (content != 0) return@LazyColumn
        if (which == Page.MESSAGES) {
            item("chat") { Sample(which, "familia", remember { Feeds() }) }
            items(STEPS) { step ->
                Sample(which, "ana", remember { Feeds(messages = sampleMessages().copy(answer = Answer("ana", step))) })
            }
        }
        if (which == Page.TRIPS) item("trip") { Sample(which, "5", remember { Feeds() }) }
        if (which == Page.CLUSTER) items(ClusterView.entries.drop(1)) {
            Sample(which, feeds = remember { Feeds() }, start = DeckConfig(cluster = it))
        }
    }
}

private val STEPS = listOf(Step.Listening, Step.Draft(DICTATED), Step.Sending(DICTATED), Step.Sent, Step.Failed(DICTATED))

private val VOICE = sampleVoice.let { (question, answer) ->
    listOf(
        VoiceState.Idle, VoiceState.Listening(), VoiceState.Listening(question), VoiceState.Working(question),
        VoiceState.Answer(question, answer), VoiceState.Failed, VoiceState.Unavailable,
    )
}
