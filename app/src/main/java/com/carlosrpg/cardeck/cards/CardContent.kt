package com.carlosrpg.cardeck.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.car.CarRepository
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.media.MediaCommand
import com.carlosrpg.cardeck.media.MediaState
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.nav.Route
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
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
}

/** Their feeds do not exist yet. */
internal val PLACEHOLDERS = setOf(BuiltinCard.TRIPS, BuiltinCard.NOTIFICATIONS, BuiltinCard.MESSAGES)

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
    else ->
        DeckCard(Modifier.fillMaxSize(), type, title = stringResource(type.label)) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Glyph(type.icon, size = 44, color = DeckTheme.colors.muted) }
        }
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
