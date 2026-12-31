package com.carlosrpg.cardeck.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph

/** What a card shows is drawn here, over the whole pane, in the user's theme and the prototype's units. */
interface CardActions {
    /** The app over the centre, or over the whole screen when it cannot be in a window. */
    fun openApp(packageName: String)

    /** One line for the driver in the status strip, for a moment. */
    fun say(text: String)
}

/**
 * A built-in card. [size] is its place in cells, at least one of `type.sizes(grid)`; its pixels depend on the screen, so a card lays
 * itself out by its constraints. Its lifecycle is stopped while the deck is hidden: read feeds with `collectAsStateWithLifecycle`.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun CardContent(type: BuiltinCard, size: CellSize, actions: CardActions) =
    DeckCard(Modifier.fillMaxSize(), type, title = stringResource(type.label)) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Glyph(type.icon, size = 44, color = DeckTheme.colors.muted) }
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
