package com.carlosrpg.cardeck.cards

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.isMoving
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.media.MediaCommand
import com.carlosrpg.cardeck.media.MediaState
import com.carlosrpg.cardeck.messages.Messages
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.nav.Route
import com.carlosrpg.cardeck.notifications.Alerts
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.trip.Trips
import com.carlosrpg.cardeck.weather.WeatherState
import kotlinx.coroutines.flow.StateFlow

/** What a card shows and does goes through here, over the whole pane, in the user's theme and the prototype's units. */
interface CardActions {
    val car: CarRepository
    val apps: StateFlow<List<InstalledApp>>

    /** Packages, in the user's order; empty: none chosen. */
    val favourites: List<String>

    /** Where a card puts its buttons. */
    val driver: DriverSide

    /** Opens the page where the favourites are chosen. */
    fun chooseFavourites()

    /** The app over the centre, or over the whole screen when it cannot be in a window. */
    fun openApp(packageName: String)

    /** Runs a control of the car, and tells the driver in the status strip why it did not go through. */
    fun tell(control: suspend () -> Verdict)

    val media: StateFlow<MediaState>

    /** To the player that the card shows. */
    fun command(command: MediaCommand)

    /** Null: no app is guiding. */
    val route: StateFlow<Route?>

    /** Packages of the user's own map apps, the preferred first. */
    val mapApps: List<String>

    val weather: StateFlow<WeatherState>
    fun retryWeather()

    /** Without it neither the apps' media nor the route can be seen. */
    val notificationAccess: StateFlow<Boolean>

    /** Opens the page with what is missing and the commands that give it. */
    fun showPermissions()

    val alerts: Alerts
    val messages: Messages
    val trips: Trips

    /** The user allows what people wrote to be shown also while the car moves. */
    val messagesInMotion: Boolean
    fun allowMessagesInMotion(on: Boolean)

    /** Closes the page that is open. */
    fun goBack()

    /** Opens their page. */
    fun showAlerts()

    /** Their page, with the conversation [id] open; null: the list. */
    fun showMessages(id: String? = null)
    fun showTrips(id: String? = null)
}

/** Whether what people wrote may be on the screen. A car that does not say how fast it goes counts as moving. */
@Composable
internal fun CardActions.showsMessages() = messagesInMotion || !isMoving(car.shown(CarGroup.DRIVE))

/**
 * A built-in card. [size] is its place in cells, at least one of `type.sizes(grid)`; its pixels depend on the screen, so a card lays
 * itself out by its constraints. Its lifecycle is stopped while the deck is hidden: read feeds with `collectAsStateWithLifecycle`.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun CardContent(type: BuiltinCard, size: CellSize, actions: CardActions) = when (type) {
    BuiltinCard.MEDIA -> MediaCard(actions)
    BuiltinCard.CLIMATE -> ClimateCard(actions)
    BuiltinCard.CAR_MODE -> CarModeCard(actions)
    BuiltinCard.AUTONOMY -> AutonomyCard(actions)
    BuiltinCard.NAVIGATION -> NavigationCard(actions)
    BuiltinCard.ASSIST -> AssistCard(actions)
    BuiltinCard.WEATHER -> WeatherCard(actions)
    BuiltinCard.TYRES -> TyresCard(actions)
    BuiltinCard.CONSUMPTION -> ConsumptionCard(actions)
    BuiltinCard.CLOCK -> ClockCard(actions)
    BuiltinCard.FAVOURITES -> FavouritesCard(actions)
    BuiltinCard.TRIPS -> TripsCard(actions)
    BuiltinCard.NOTIFICATIONS -> AlertsCard(actions)
    BuiltinCard.MESSAGES -> MessagesCard(actions)
}

@get:StringRes
val BuiltinCard.label
    get() = when (this) {
        BuiltinCard.MEDIA -> R.string.card_media
        BuiltinCard.CLIMATE -> R.string.card_climate
        BuiltinCard.CAR_MODE -> R.string.card_car_mode
        BuiltinCard.AUTONOMY -> R.string.card_autonomy
        BuiltinCard.NAVIGATION -> R.string.card_navigation
        BuiltinCard.ASSIST -> R.string.card_assist
        BuiltinCard.WEATHER -> R.string.card_weather
        BuiltinCard.TRIPS -> R.string.card_trips
        BuiltinCard.NOTIFICATIONS -> R.string.card_notifications
        BuiltinCard.MESSAGES -> R.string.card_messages
        BuiltinCard.TYRES -> R.string.card_tyres
        BuiltinCard.CONSUMPTION -> R.string.card_consumption
        BuiltinCard.CLOCK -> R.string.card_clock
        BuiltinCard.FAVOURITES -> R.string.card_favourites
    }

val BuiltinCard.icon
    get() = when (this) {
        BuiltinCard.MEDIA -> DeckIcon.MUSIC
        BuiltinCard.CLIMATE -> DeckIcon.TEMPERATURE
        BuiltinCard.CAR_MODE -> DeckIcon.BATTERY_MODE
        BuiltinCard.AUTONOMY -> DeckIcon.BATTERY
        BuiltinCard.NAVIGATION -> DeckIcon.TURN_RIGHT
        BuiltinCard.ASSIST -> DeckIcon.LANE
        BuiltinCard.WEATHER -> DeckIcon.CLOUDY
        BuiltinCard.TRIPS -> DeckIcon.TRIP
        BuiltinCard.NOTIFICATIONS -> DeckIcon.NOTIFICATIONS
        BuiltinCard.MESSAGES -> DeckIcon.MESSAGE
        BuiltinCard.TYRES -> DeckIcon.TYRE
        BuiltinCard.CONSUMPTION -> DeckIcon.CHARGE
        BuiltinCard.CLOCK -> DeckIcon.CLOCK
        BuiltinCard.FAVOURITES -> DeckIcon.APPS
    }
