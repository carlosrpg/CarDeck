package com.carlosrpg.cardeck.shell

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.CarInfoProxy
import app.jconfig.carbus.carinfo.TelemetryIds
import app.jconfig.carbus.carinfo.VDEventCarInfo
import app.jconfig.carbus.media.CarMedia
import app.jconfig.carbus.media.VdbusCarMedia
import app.jconfig.carbus.mock.MockBus
import app.jconfig.carbus.mock.MockCarEventTransport
import app.jconfig.carbus.mock.MockCarMedia
import app.jconfig.carbus.vdbus.CarEventClient
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.Apps
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.GpsSpeed
import com.carlosrpg.cardeck.car.MockCar
import com.carlosrpg.cardeck.car.positions
import com.carlosrpg.cardeck.cluster.CarCluster
import com.carlosrpg.cardeck.cluster.ClusterControl
import com.carlosrpg.cardeck.cluster.ClusterFeeds
import com.carlosrpg.cardeck.cluster.SimulatedCluster
import com.carlosrpg.cardeck.media.MediaRepository
import com.carlosrpg.cardeck.messages.Messages
import com.carlosrpg.cardeck.messages.PhoneMessenger
import com.carlosrpg.cardeck.model.ConfigStore
import com.carlosrpg.cardeck.nav.NavFeed
import com.carlosrpg.cardeck.notifications.Alerts
import com.carlosrpg.cardeck.notifications.AlertsFeed
import com.carlosrpg.cardeck.shell.lab.DICTATED
import com.carlosrpg.cardeck.shell.lab.Lab
import com.carlosrpg.cardeck.shell.lab.sampleAlerts
import com.carlosrpg.cardeck.shell.lab.sampleMessages
import com.carlosrpg.cardeck.shell.lab.sampleRoutes
import com.carlosrpg.cardeck.shell.lab.sampleTrips
import com.carlosrpg.cardeck.shell.lab.sampleVoice
import com.carlosrpg.cardeck.shell.lab.simulatedForecast
import com.carlosrpg.cardeck.trip.TripPrices
import com.carlosrpg.cardeck.trip.TripRecorder
import com.carlosrpg.cardeck.trip.TripStore
import com.carlosrpg.cardeck.trip.Trips
import com.carlosrpg.cardeck.trip.readTrip
import com.carlosrpg.cardeck.update.Updater
import com.carlosrpg.cardeck.voice.CarEar
import com.carlosrpg.cardeck.voice.Speaker
import com.carlosrpg.cardeck.voice.Voice
import com.carlosrpg.cardeck.voice.obey
import com.carlosrpg.cardeck.weather.WeatherRepository
import com.carlosrpg.cardeck.window.CarSignals
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.HideReason
import com.carlosrpg.cardeck.window.RvcSignal
import com.carlosrpg.cardeck.window.TitleBar
import com.desaysv.ivi.vdb.event.id.rvc.VDEventRvc
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

/** What the whole process shares, wired by hand. */
class DeckApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var signals: CarSignals private set
    lateinit var car: CarRepository private set

    /** The simulated car of the emulator build; null in the car. */
    val mock = if (BuildConfig.USE_MOCK) MockSignals() else null

    /** Invented messages, notifications, voice and trips; false in a debug build with this file, to try the real feeds beside the mock car. */
    private val samples by lazy { mock != null && !(BuildConfig.DEBUG && File(filesDir, "real-feeds").exists()) }
    lateinit var controller: DeckController private set
    val apps by lazy { Apps(this, scope) }
    val gps by lazy { GpsSpeed(this) }

    /** First used on the main thread, where the vendor's client must be bound: by [cluster]. */
    val media by lazy {
        val source: CarMedia? = if (mock != null) MockCarMedia() else vendor { VdbusCarMedia.create(this).apply { bind() } }
        MediaRepository(this, scope, source)
    }
    val nav by lazy { NavFeed(this, scope) }
    val weather by lazy { WeatherRepository(this, scope, mock?.let { { simulatedForecast() } }) }
    val cluster by lazy {
        ClusterControl(
            this, scope, if (mock != null) SimulatedCluster else vendor { CarCluster(this) },
            ClusterFeeds(
                controller.state.map { it?.config }.stateIn(scope, SharingStarted.Eagerly, null), car, media.state, weather.state,
                trips.state,
            ),
        ).apply { start() }
    }
    val updater by lazy {
        Updater(this, scope, car.watch(CarGroup.DRIVE)) { controller.state.value?.config?.autoUpdate == true }
    }

    private val recorder by lazy {
        TripRecorder(TripStore(filesDir), scope, { at -> car.look { readTrip(it, at) } }, {
            controller.ready().config.let { TripPrices(it.litrePrice, it.kwhPrice) }
        }, positions = positions(this))
    }
    val trips by lazy { if (samples) Trips(sampleTrips(), routes = sampleRoutes()) else Trips(recorder = recorder) }

    /** Null in the simulation, which has its own. */
    val alertsFeed by lazy {
        if (samples) null else AlertsFeed(this, scope, { alerts.show(it) }, { messages.show(it) }, ::isPlaced)
    }
    val alerts: Alerts by lazy { alertsFeed?.let { Alerts(source = it) } ?: Alerts(sampleAlerts()) }
    val ear by lazy { CarEar(this, scope) { DeckService.start(this, DeckService.ACTION_MICROPHONE) } }
    val messages: Messages by lazy {
        alertsFeed?.let { Messages(scope, messenger = PhoneMessenger(this, it, ear, Speaker(this), ::say)) }
            ?: Messages(scope, sampleMessages(), DICTATED)
    }
    val voice by lazy {
        if (samples) Voice(scope, sampleVoice) else {
            Voice(scope, ear = ear, hush = { messages.silence() }, obey = { obey(it) })
        }
    }

    /** Given over adb, with no callback to the app. */
    val notificationAccess: StateFlow<Boolean> by lazy {
        flow {
            while (true) {
                emit(Permissions.hearsNotifications(this@DeckApp))
                delay(ACCESS_MS)
            }
        }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(), true)
    }
    val lab by lazy { Lab(this) }
    val titleBar by lazy { TitleBar(this) }

    private val enabled get() = controller.state.filterNotNull().map { it.config.enabled }.distinctUntilChanged()

    override fun onCreate() {
        super.onCreate()
        val bus: CarBus = mock?.bus ?: CarInfoProxy
        // On the main thread, or the vendor's proxy never connects.
        bus.init(this)
        val events = mock?.let { CarEventClient(MockCarEventTransport(it.events)) } ?: vendor { CarEventClient.create(this) }
        signals = CarSignals(bus, events)
        car = CarRepository(bus, scope, signals::gear, ::hideClimatePanel, gps = gps::kmh)
        controller = DeckController(ConfigStore(File(filesDir, "deck.json")), scope).apply { start(apps::packages) }
        scope.launch {
            // What the deck can come up without waits, one after the other: Android ends a process that takes too long in here.
            yield()
            apps.start { controller.send(DeckEvent.Installed(it)) }
            yield()
            cluster
            yield()
            alertsFeed?.let { launch { it.watch() } }
            // Also with the deck closed, for as long as the accessibility service keeps the process alive.
            if (!samples) enabled.collectLatest { if (it) recorder.run() }
        }
        scope.launch { DeckAccessibilityService.running.collect { if (it != null) DeckService.startAgain(this@DeckApp) } }
        scope.launch {
            enabled.collectLatest { on ->
                if (on) {
                    // Time for the system to bind the service itself: forcing it would cut off one that is just connecting.
                    delay(BIND_GRACE_MS)
                    DeckAccessibilityService.enable(this@DeckApp)
                } else if (DeckAccessibilityService.mayEnable(this@DeckApp)) {
                    // Without that grant only a computer could switch it on again: then it stays.
                    DeckAccessibilityService.running.collect { it?.disableSelf() }
                }
            }
        }
    }

    /** Not while the deck is hidden. What became of an answer must be seen before it is sent again; any other line is soon too late. */
    private fun say(text: String) {
        val keep = listOf(R.string.talk_unsure, R.string.talk_not_sent, R.string.talk_send_again).any { text == getString(it) }
        scope.launch {
            withTimeoutOrNull(if (keep) Long.MAX_VALUE else LINE_MS) { DeckService.state.first { it.wanted && it.hidden == null } }
                ?: return@launch
            DeckService.running.value?.say(text, keep)
        }
    }

    /** Waits for the window of [app], which was just asked to open: in its place, or in front of the whole screen, which hides the deck. */
    private suspend fun isPlaced(app: String): Boolean {
        val service = DeckService.running.value ?: return false
        return withTimeoutOrNull(PLACED_MS) {
            combine(service.arranged, DeckService.state, DeckAccessibilityService.screen) { all, state, screen ->
                all?.any { it.app == app && it.bounds != null } == true ||
                    state.hidden in OVER_WHOLE_SCREEN && screen?.apps?.firstOrNull()?.packageName == app
            }.first { it }
        } != null
    }

    /** Null when the vendor's client cannot start here. */
    private fun <T : Any> vendor(start: () -> T): T? = try {
        start()
    } catch (e: RuntimeException) {
        null.also { Log.w(TAG, "no VDBus", e) }
    } catch (e: LinkageError) {
        null.also { Log.w(TAG, "no VDBus", e) }
    }

    /**
     * Asks the car's climate app to hide its panel now, as the car's own settings app does; the close request on HVAC item 9 that
     * follows keeps it from coming back. Best effort: the service may refuse a third-party app.
     */
    private fun hideClimatePanel() {
        try {
            startService(
                Intent().setClassName("com.desaysv.svhvac", "com.desaysv.svhvac.service.HvacService")
                    .putExtra("type", "com.desaysv.svhvac.CLOSE_PANEL"),
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "climate panel", e)
        }
    }

    private companion object {
        const val TAG = "DeckApp"
        const val BIND_GRACE_MS = 4_000L
        const val ACCESS_MS = 3_000L
        const val PLACED_MS = 8_000L
        const val LINE_MS = 5_000L
        val OVER_WHOLE_SCREEN = setOf(HideReason.OTHER_APP, HideReason.PROJECTION)
    }
}

val Context.deck get() = applicationContext as DeckApp

/** A car that is not there: its values and its camera. */
class MockSignals {
    val bus = MockCar()
    val events = MockBus()

    init {
        setCamera(RvcSignal.OFF)
    }

    fun setGear(code: Int) = bus.sendItemValue(
        VDEventCarInfo.MODULE_READONLY_INFO, TelemetryIds.ITEM_GEAR, code,
    )

    fun setCamera(code: Int) {
        val status = mapOf("status" to code)
        events.set(VDEventRvc.VIDEO_SIGNAL, status)
        events.set(VDEventRvc.RVC_STATUS, status)
    }
}
