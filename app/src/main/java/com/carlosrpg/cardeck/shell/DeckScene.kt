package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.CardContent
import com.carlosrpg.cardeck.cluster.ClusterPage
import com.carlosrpg.cardeck.media.MediaCommand
import com.carlosrpg.cardeck.messages.MessagesPage
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.notifications.AlertsPage
import com.carlosrpg.cardeck.settings.SettingsPage
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.CheckRow
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.DialogFrame
import com.carlosrpg.cardeck.trip.TripsPage
import com.carlosrpg.cardeck.voice.VoiceSheet
import com.carlosrpg.cardeck.window.DeckFrame
import com.carlosrpg.cardeck.window.PROJECTIONS

/** Draws [state]: which windows and panes there are, and what is in each. */
class DeckScene(private val service: DeckService, private val state: DeckState) : CardActions {
    private val config get() = state.config

    fun scene(): Scene = Scene(
        state.grid,
        apps = state.windows,
        panes = state.spots.filter { it.app == null || it.app in state.closed }.associate { key(it) to it.cell },
        focus = Scene.SHEET.takeIf { state.page == Page.APPS || state.page == Page.FAVOURITES },
        strip = { Strip(service, state) },
        // Under a page the windows stay where they were when a setting moves the rail: they must not show behind it.
        rail = { OnWallpaper { Rail(service, state) } },
        dock = { Dock(service, state) },
        pane = { id -> state.spots.find { key(it) == id }?.let { Pane(it) } },
        missing = { Missing(service, state, it) },
        over = { app, bounds, report -> overApp(service, state, app, bounds, report) },
        gone = { Gone(service, it) { service.retry() } },
        sheet = if (state.page != null || state.sheet != null || state.warning) { { Centre() } } else null,
        again = { DeckScene(service, state).scene() },
    )

    override val car get() = service.deck.car
    override val apps get() = service.deck.apps.installed
    override val favourites get() = config.favourites
    override val driver get() = config.driverSide
    override fun chooseFavourites() {
        service.controller.send(DeckEvent.Toggle(Page.FAVOURITES))
    }

    override fun openApp(packageName: String) = service.openApp(packageName)
    override fun tell(control: suspend () -> Verdict) = service.tell(control)

    override val media get() = service.deck.media.state
    override fun command(command: MediaCommand) = service.deck.media.send(command)
    override val route get() = service.deck.nav.route
    override val mapApps get() = config.appCards.find { it.id == AppCardId.NAV.id }?.let { listOfNotNull(it.chosen) + it.apps }.orEmpty()
    override val weather get() = service.deck.weather.state
    override fun retryWeather() = service.deck.weather.retry()
    override val notificationAccess get() = service.deck.notificationAccess
    override fun showPermissions() {
        service.controller.send(DeckEvent.Toggle(Page.SETTINGS))
    }

    override val alerts get() = service.deck.alerts
    override val messages get() = service.deck.messages
    override val trips get() = service.deck.trips
    override val messagesInMotion get() = config.messagesInMotion
    override fun allowMessagesInMotion(on: Boolean) {
        service.controller.send(DeckEvent.Configure { it.copy(messagesInMotion = on) })
    }

    override fun showAlerts() = show(Page.NOTIFICATIONS)
    override fun showMessages(id: String?) = show(Page.MESSAGES, id)
    override fun showTrips(id: String?) = show(Page.TRIPS, id)

    private fun show(page: Page, detail: String? = null) {
        service.controller.send(DeckEvent.Open(page, detail))
    }

    private fun key(spot: Spot) = spot.card?.key ?: "centre"

    @Composable
    private fun Pane(spot: Spot) = when (val card = spot.card) {
        is BuiltinCard -> CardContent(card, CellSize(spot.cell.cols, spot.cell.rows), this)
        else -> if (spot.app == null) Empty(service, state, card as AppCardId) else Box {
            Gone(service, spot.app) { service.controller.send(DeckEvent.Reopen(spot.app)) }
            Header(service, state, spot.app, card as AppCardId?)
        }
    }

    /** Everything that comes over the cards: a page, a sheet on it, and the warning above both. */
    @Composable
    private fun Centre() = Box(Modifier.fillMaxSize()) {
        when (state.page) {
            Page.APPS, Page.FAVOURITES -> AppsPage(service, state)
            Page.OPEN_APPS -> OpenAppsPage(service, state)
            Page.SETTINGS -> SettingsPage(config, service)
            Page.NOTIFICATIONS -> AlertsPage(this@DeckScene)
            Page.MESSAGES -> MessagesPage(this@DeckScene, state.detail)
            Page.TRIPS -> TripsPage(this@DeckScene, state.detail)
            Page.CLUSTER -> ClusterPage(config, this@DeckScene) { change -> service.controller.send(DeckEvent.Configure(change)) }
            null -> Unit
        }
        if (state.warning) return@Box Warning()
        val sheet = state.sheet ?: return@Box
        val shade = if (sheet is Sheet.Switcher) Color.Transparent else Color(0x88000000)
        val outside = Modifier.pointerInput(Unit) { detectTapGestures { service.controller.send(DeckEvent.CloseSheet) } }
        Box(Modifier.fillMaxSize().background(shade).then(outside))
        when (sheet) {
            is Sheet.Switcher -> Switcher(service, state, sheet.card)
            is Sheet.Choice -> Choice(service, sheet.action, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            Sheet.Voice -> {
                val voice = service.deck.voice
                DisposableEffect(voice) {
                    voice.listen()
                    onDispose(voice::stop)
                }
                VoiceSheet(
                    voice.state.collectAsStateWithLifecycle().value,
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
                    voice::listen, voice::stop,
                ) { service.controller.send(DeckEvent.CloseSheet) }
            }
            Sheet.Rail -> Box(
                Modifier.align(if (config.driverSide == DriverSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                    .width(DeckFrame.RAIL.dp).fillMaxHeight().background(DeckTheme.colors.background, DeckTheme.style.button)
                    .padding(vertical = 8.dp),
            ) { Rail(service, state) }
        }
    }

    @Composable
    private fun Warning() {
        val whole = state.fullScreen
        var silent by remember { mutableStateOf(false) }
        fun answer(answer: VideoAnswer) {
            service.controller.send(DeckEvent.Video(answer, silent))
            if (whole != null && answer == VideoAnswer.KEEP) service.openFullScreen(whole)
        }
        DialogFrame(
            stringResource(R.string.video_title), stringResource(R.string.video_text),
            extra = { CheckRow(stringResource(R.string.video_check), silent) { silent = it } },
            actions = {
                val button = Modifier.weight(1f).fillMaxHeight()
                val careful = stringResource(if (whole == null) R.string.video_audio else R.string.video_not_open)
                BigButton(careful, button, main = true) { answer(VideoAnswer.AUDIO) }
                BigButton(stringResource(R.string.video_keep), button) { answer(VideoAnswer.KEEP) }
            },
        )
    }
}

/** An app chosen by the user: over the centre, or over the whole screen when it cannot be in a window or is a phone's projection. */
fun DeckService.openApp(app: String) {
    if (app in PROJECTIONS || deck.apps.find(app)?.resizable == false) openWhole(app) else controller.send(DeckEvent.OpenApp(app))
}

/** An app chosen by the user, over the whole screen. Video asks first: the deck cannot warn while it is hidden. */
fun DeckService.openWhole(app: String) {
    if (controller.state.value?.mustAsk(app) == true) controller.send(DeckEvent.AskFullScreen(app)) else openFullScreen(app)
}
