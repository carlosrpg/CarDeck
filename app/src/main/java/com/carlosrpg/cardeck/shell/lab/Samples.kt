package com.carlosrpg.cardeck.shell.lab

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.jconfig.carbus.carinfo.Gear
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.MockCar
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.CardContent
import com.carlosrpg.cardeck.cards.SkyArt
import com.carlosrpg.cardeck.media.MediaCommand
import com.carlosrpg.cardeck.media.MediaState
import com.carlosrpg.cardeck.media.Track
import com.carlosrpg.cardeck.media.positionAt
import com.carlosrpg.cardeck.messages.Messages
import com.carlosrpg.cardeck.messages.MessagesState
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.nav.Route
import com.carlosrpg.cardeck.nav.Turn
import com.carlosrpg.cardeck.notifications.Alerts
import com.carlosrpg.cardeck.notifications.AlertsState
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.trip.Trips
import com.carlosrpg.cardeck.trip.TripsState
import com.carlosrpg.cardeck.weather.Day
import com.carlosrpg.cardeck.weather.Forecast
import com.carlosrpg.cardeck.weather.Sky
import com.carlosrpg.cardeck.weather.WeatherProblem
import com.carlosrpg.cardeck.weather.WeatherState
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The feeds of a card that is not of the deck: only the gallery makes them. */
internal class Feeds(
    media: MediaState = MediaState(sampleTrack), route: Route? = sampleRoute, weather: WeatherState = WeatherState(simulatedForecast()),
    val access: Boolean = true, val alerts: Alerts = Alerts(sampleAlerts()), val trips: Trips = Trips(sampleTrips()),
    val messages: MessagesState = sampleMessages(),
) {
    val media = MutableStateFlow(media)
    val route = MutableStateFlow(route)
    val weather = MutableStateFlow(weather)
}

/** What a card of the gallery does stays there: no app is opened and no player is told anything. */
internal class SampleActions(
    override val car: CarRepository, override val apps: StateFlow<List<InstalledApp>>, private val feeds: Feeds, scope: CoroutineScope,
    private val side: () -> DriverSide = { DriverSide.LEFT }, private val go: (Page, String?) -> Unit = { _, _ -> },
    private val said: (suspend () -> Verdict) -> Unit = {},
) : CardActions {
    override val alerts get() = feeds.alerts
    override val trips get() = feeds.trips
    override val messages = Messages(scope, feeds.messages, DICTATED)
    override var messagesInMotion by mutableStateOf(false)
        private set

    override fun allowMessagesInMotion(on: Boolean) {
        messagesInMotion = on
    }

    override fun goBack() = Unit
    override fun showAlerts() = go(Page.NOTIFICATIONS, null)
    override fun showMessages(id: String?) = go(Page.MESSAGES, id)
    override fun showTrips(id: String?) = go(Page.TRIPS, id)
    override val favourites get() = emptyList<String>()
    override val driver get() = side()
    override fun chooseFavourites() = Unit
    override fun openApp(packageName: String) = Unit
    override fun tell(control: suspend () -> Verdict) = said(control)
    override val media get() = feeds.media
    override fun command(command: MediaCommand) {
        val now = SystemClock.elapsedRealtime()
        feeds.media.value = feeds.media.value.let { state ->
            val playing = command != MediaCommand.PAUSE
            state.copy(track = state.track?.let { it.copy(playing = playing, positionMs = it.positionAt(now), at = now) })
        }
    }

    override val route get() = feeds.route
    override val mapApps get() = emptyList<String>()
    override val weather get() = feeds.weather
    override fun retryWeather() = Unit
    override val notificationAccess = MutableStateFlow(feeds.access)
    override fun showPermissions() = Unit
}

/** Also the weather of the build for the emulator. */
internal fun simulatedForecast(sky: Sky = Sky.PARTLY_CLOUDY, isDay: Boolean = true): Forecast {
    val today = LocalDate.now()
    val max = listOf(27, 29, 24, 22, 25, 26, 23)
    val min = listOf(17, 18, 16, 15, 15, 17, 14)
    val days = listOf(sky, Sky.CLEAR, Sky.RAIN, Sky.THUNDER, Sky.CLOUDY, Sky.DRIZZLE, Sky.FOG)
        .mapIndexed { i, s -> Day(today.plusDays(i.toLong()), s, max[i], min[i]) }
    return Forecast(23, sky, isDay, days, System.currentTimeMillis(), "São Paulo")
}

private val cover: ImageBitmap by lazy {
    ImageBitmap(320, 320).also { bitmap ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(320f, 320f)) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1B2A49), Color(0xFFB5446E), Color(0xFFF4A259))))
            drawCircle(Color(0xFFFFE8B0), 62f, Offset(160f, 176f))
            drawRect(Color(0xFF14304A), Offset(0f, 206f), Size(320f, 114f))
            repeat(5) { drawRect(Color(0xFFFFE8B0).copy(alpha = .5f), Offset(112f + it * 9, 220f + it * 18), Size(96f - it * 18, 6f)) }
        }
    }
}

private val sampleTrack = Track(
    "Bluetooth", null, "Maré alta", "Os Faróis", cover, true, 74_000, SystemClock.elapsedRealtime(), 1f, 214_000,
)
private val sampleRoute = Route(
    "", Turn.RIGHT, null, "350 m", "Avenida Brigadeiro Faria Lima", "18:42", "12 min", "6,8 km",
)

/** What each card says when things are not as they should be, or do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardStates(start: Start) {
    val scope = rememberCoroutineScope()
    val car = remember { CarRepository(MockCar(), scope, { Gear.P }) }
    val installed = LocalContext.current.deck.apps.installed
    val long = sampleTrack.copy(
        title = "Concerto para piano e orquestra nº 2 em dó menor, Op. 18",
        artist = "Orquestra Sinfônica do Estado", art = null, playing = false,
    )
    val radio = Track("Rádio", title = "Rádio", takes = emptySet())
    val some = remember { installed.value.firstOrNull()?.packageName }
    val media = listOf(
        Feeds(MediaState(long)), Feeds(MediaState(radio)), Feeds(MediaState(lastApp = some)), Feeds(MediaState(), access = false),
        Feeds(MediaState(carSilent = true)),
    )
    val routes = listOf(
        Feeds(
            route = sampleRoute.copy(turn = Turn.ROUNDABOUT, distance = "1,2 km", street = "Rodovia Presidente Castelo Branco, saída 23B"),
        ),
        Feeds(route = Route("", street = "Aeroporto Internacional", arrival = "5:11 PM")),
        Feeds(route = sampleRoute.copy(turn = Turn.ARRIVE, distance = "80 m", arrival = null, duration = null, remaining = null)),
        Feeds(route = null), Feeds(route = null, access = false),
    )
    val moving = remember {
        // On its display too: no speed there counts as moving in any case.
        CarRepository(MockCar().apply { setSpeed(62) }, scope, { Gear.D })
    }
    val alerts = listOf(
        Feeds(alerts = Alerts(sampleAlerts().run { copy(all = all.take(1)) })), Feeds(alerts = Alerts(AlertsState(ready = true))),
        Feeds(alerts = Alerts(AlertsState(ready = true)), access = false), Feeds(alerts = Alerts()),
    )
    val chats = listOf(Feeds(messages = MessagesState(ready = true)), Feeds(messages = MessagesState()))
    val trips = listOf(
        Feeds(trips = Trips(sampleTrips().copy(current = null))), Feeds(trips = Trips(TripsState(ready = true))), Feeds(trips = Trips()),
    )
    val weather = WeatherProblem.entries.map { Feeds(weather = WeatherState(problem = it)) } + Feeds(weather = WeatherState())
    LazyColumn(
        state = rememberLazyListState(start.item), contentPadding = PaddingValues(bottom = 14.dp),
        verticalArrangement = spacedBy(Space.gap),
    ) {
        item {
            DeckCard {
                FlowRow(horizontalArrangement = spacedBy(14.dp), verticalArrangement = spacedBy(Space.gap)) {
                    Sky.entries.forEach { sky -> SkyArt(sky, true, 88.dp) }
                    listOf(Sky.CLEAR, Sky.PARTLY_CLOUDY).forEach { SkyArt(it, false, 88.dp) }
                    Sky.entries.forEach { sky -> SkyArt(sky, true, 38.dp) }
                }
            }
        }
        for ((card, all) in listOf(BuiltinCard.MEDIA to media, BuiltinCard.NAVIGATION to routes, BuiltinCard.WEATHER to weather)) {
            for (feeds in all) item {
                val actions = remember { SampleActions(car, installed, feeds, scope) }
                FlowRow(horizontalArrangement = spacedBy(Space.gap), verticalArrangement = spacedBy(Space.gap)) {
                    // Of the two grids: the row that is widest, the strip and the short strip, and the two narrow ones.
                    val media = listOf(760 to 160, 509 to 74, 348 to 110, 509 to 160)
                    val sizes = if (card == BuiltinCard.MEDIA) media else listOf(760 to 160, 378 to 160)
                    (sizes + listOf(248 to 246, 168 to 232)).forEach { (w, h) ->
                        Box(Modifier.size(w.dp, h.dp)) { CardContent(card, CellSize(2, 2), actions) }
                    }
                }
            }
        }
        item { Three(BuiltinCard.MESSAGES, remember { SampleActions(moving, installed, Feeds(), scope) }) }
        item { Three(BuiltinCard.NOTIFICATIONS, remember { SampleActions(moving, installed, Feeds(), scope) }) }
        for ((card, all) in listOf(BuiltinCard.NOTIFICATIONS to alerts, BuiltinCard.MESSAGES to chats, BuiltinCard.TRIPS to trips)) {
            for (feeds in all) item { Three(card, remember { SampleActions(car, installed, feeds, scope) }) }
        }
    }
}

/** The three widths that the newer cards are laid out for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Three(card: BuiltinCard, actions: CardActions) = FlowRow(
    horizontalArrangement = spacedBy(Space.gap), verticalArrangement = spacedBy(Space.gap),
) {
    listOf(769 to 332, 378 to 246, 258 to 232).forEach { (w, h) ->
        Box(Modifier.size(w.dp, h.dp)) { CardContent(card, CellSize(3, 3), actions) }
    }
}

/**
 * Real sessions and notifications of the deck's own, so that the emulator tries the same way that those of the other apps take.
 * Only the build with the simulated car has these buttons.
 */
@Composable
internal fun MockFeedButtons() = Column(verticalArrangement = spacedBy(8.dp)) {
    val context = LocalContext.current.applicationContext
    val mock = remember { MockFeeds(context) }
    Words(stringResource(R.string.mock_feeds))
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp)) {
        BigButton(stringResource(R.string.mock_play)) { mock.play() }
        BigButton(stringResource(R.string.mock_stop)) { mock.stop() }
        BigButton(stringResource(R.string.mock_route)) { mock.waze() }
        BigButton(stringResource(R.string.mock_route_maps)) { mock.maps() }
        BigButton(stringResource(R.string.mock_route_end)) { mock.end() }
    }
}

internal class MockFeeds(private val context: Context) {
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun play() {
        val session = session ?: MediaSession(context, "CarDeck").also {
            it.setCallback(object : MediaSession.Callback() {
                override fun onPlay() = show(it, true)
                override fun onPause() = show(it, false)
                override fun onSkipToNext() = next(it, 1)
                override fun onSkipToPrevious() = next(it, -1)
            })
            session = it
        }
        next(session, 0)
        session.isActive = true
    }

    private fun next(session: MediaSession, by: Int) {
        song += by
        session.setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Maré alta ${song + 1}")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Os Faróis").putLong(MediaMetadata.METADATA_KEY_DURATION, 214_000)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover.asAndroidBitmap()).build(),
        )
        since = SystemClock.elapsedRealtime()
        position = 0
        show(session, true)
    }

    private fun show(session: MediaSession, playing: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (session.controller.playbackState?.state == PlaybackState.STATE_PLAYING) position += now - since
        since = now
        val actions = PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        session.setPlaybackState(
            PlaybackState.Builder().setActions(actions)
                .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position, 1f, now).build(),
        )
    }

    fun stop() {
        session?.release()
        session = null
    }

    fun waze() {
        turn = (turn + 1) % TURNS.size
        val (name, metres) = TURNS[turn]
        val data = Bundle().apply {
            putString("com.carlosrpg.wazenotify.MANEUVER", name)
            putInt("com.carlosrpg.wazenotify.TURN_METERS", metres)
            putInt("com.carlosrpg.wazenotify.REMAINING_METERS", 6_800)
            putString("com.carlosrpg.wazenotify.STREET", "Avenida Brigadeiro Faria Lima")
        }
        post("$metres m", "Avenida Brigadeiro Faria Lima", "12 min · 6.8 km", data)
    }

    fun maps() = post("Rua Augusta", "Aeroporto Internacional - Chegada: 18:42 -3 GMT", null, Bundle())

    fun end() = notifications.cancel(ID)

    private fun post(title: String, text: String, sub: String?, data: Bundle) {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Mock", NotificationManager.IMPORTANCE_LOW))
        notifications.notify(
            ID,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_deck).setCategory(Notification.CATEGORY_NAVIGATION)
                .setContentTitle(title).setContentText(text)
                .setSubText(sub).setLargeIcon(Icon.createWithBitmap(arrow())).addExtras(data).build(),
        )
    }

    /** Two tones on nothing, as a map app draws it. */
    private fun arrow(): Bitmap = ImageBitmap(96, 96).also { bitmap ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(96f, 96f)) {
            drawLine(Color(0xFF7A7A7A), Offset(40f, 10f), Offset(40f, 50f), 12f)
            drawLine(Color.White, Offset(40f, 88f), Offset(40f, 44f), 12f)
            drawLine(Color.White, Offset(34f, 44f), Offset(82f, 44f), 12f)
            drawLine(Color.White, Offset(62f, 24f), Offset(84f, 46f), 11f)
            drawLine(Color.White, Offset(62f, 66f), Offset(84f, 42f), 11f)
        }
    }.asAndroidBitmap()

    private companion object {
        const val CHANNEL = "mock"
        const val ID = 900
        val TURNS = listOf("TURN_RIGHT" to 350, "ROUNDABOUT_LEFT" to 1_200, "KEEP_LEFT" to 90, "APPROACHING_DESTINATION" to 40)

        // Beyond the page, as another app's would be.
        var session: MediaSession? = null
        var song = 0
        var turn = -1
        var since = 0L
        var position = 0L
    }
}
