package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.nav.MAP_APPS
import com.carlosrpg.cardeck.nav.Route
import com.carlosrpg.cardeck.nav.Turn
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press

/** The next turn, how far, onto what, and the end of the route. A tap opens the map app. */
@Composable
internal fun NavigationCard(actions: CardActions) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val shown by actions.route.collectAsStateWithLifecycle()
    val route = shown ?: return@BoxWithConstraints DeckCard(Modifier.fillMaxSize(), BuiltinCard.NAVIGATION) {
        NoRoute(actions, small = this@BoxWithConstraints.maxHeight < 200.dp && this@BoxWithConstraints.maxWidth < 500.dp)
    }
    val apps by actions.apps.collectAsStateWithLifecycle()
    val open = stringResource(R.string.navigation_open)
    val card = Modifier.fillMaxSize().then(
        if (apps.none { it.packageName == route.app }) Modifier else {
            Modifier.semantics { onClick(open, null) }.press(DeckTheme.style.card, Color.Transparent) { actions.openApp(route.app) }
        },
    )
    val narrow = maxWidth < 200.dp
    DeckCard(card, BuiltinCard.NAVIGATION, padding = PaddingValues(if (narrow) 12.dp else Space.card)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val high = maxHeight
            val wide = maxWidth
            when {
                wide >= 560.dp && high < 200.dp -> Row(Modifier.fillMaxSize(), spacedBy(22.dp), Alignment.CenterVertically) {
                    Arrow(route, high)
                    Column(Modifier.weight(1f)) {
                        Distance(route, 60)
                        Street(route, 24, 2)
                    }
                    if (route.arrival != null) {
                        Spacer(Modifier.width(1.dp).fillMaxHeight(.8f).background(DeckTheme.colors.track))
                        Column(Modifier.width(188.dp), spacedBy(2.dp)) {
                            Words(stringResource(R.string.navigation_arrival), size = TextSize.SMALL, color = DeckTheme.colors.muted)
                            Numeral(route.arrival, if (route.arrival.length > 5) 32 else 44)
                            Rest(route)
                        }
                    } else Rest(route)
                }
                high < 170.dp -> Column(Modifier.fillMaxSize(), spacedBy(8.dp)) {
                    Row(Modifier.weight(1f), spacedBy(16.dp), Alignment.CenterVertically) {
                        Arrow(route, high - 34.dp)
                        Column(Modifier.weight(1f)) {
                            Distance(route, 40)
                            Street(route, 20, 2)
                        }
                    }
                    End(route)
                }
                else -> Column(Modifier.fillMaxSize(), spacedBy(8.dp)) {
                    // As large as leaves a line for the distance beside it, or under it in the narrowest.
                    val arrow = minOf(high * .42f, wide * if (narrow) .5f else .42f)
                    if (narrow) {
                        Arrow(route, arrow)
                        Distance(route, 38)
                    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(14.dp)) {
                        Arrow(route, arrow)
                        Distance(route, distanceSize(route, wide - arrow - 14.dp), Modifier.weight(1f))
                    }
                    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.CenterStart) { Street(route, if (narrow) 18 else 24, 2) }
                    End(route, short = narrow)
                }
            }
        }
    }
}

/** A digit is about .6 as wide as it is high, and the unit takes 34. */
private fun distanceSize(route: Route, room: Dp): Int {
    val digits = route.distance?.substringBeforeLast(' ')?.length ?: 3
    return ((room.value - 34) / (digits * .62f)).toInt().coerceIn(30, 84)
}

@Composable
private fun Arrow(route: Route, side: Dp) = Box(
    Modifier.size(side).background(DeckTheme.colors.accent, DeckTheme.style.tile), Alignment.Center,
) {
    val ink = DeckTheme.colors.onAccent
    val picture = route.arrow
    if (picture != null) Icon(picture, null, Modifier.size(side * .74f), tint = ink) else {
        Glyph(route.turn?.icon ?: DeckIcon.NAVIGATE, size = (side.value * .66f).toInt(), color = ink)
    }
}

@Composable
private fun Distance(route: Route, size: Int, modifier: Modifier = Modifier) {
    val distance = route.distance ?: return
    Numeral(distance.substringBeforeLast(' '), size, modifier, unit = distance.substringAfterLast(' ', ""), unitSize = 20)
}

@Composable
private fun Street(route: Route, size: Int, lines: Int) =
    route.street?.let { FittedWords(it, Modifier.fillMaxWidth(), size, lines, bold = true) }

/** The time first, which is what is looked for. */
@Composable
private fun End(route: Route, short: Boolean = false) = Row(Modifier.fillMaxWidth(), spacedBy(10.dp), Alignment.CenterVertically) {
    route.arrival?.let { Words(it, size = 20, bold = true, color = DeckTheme.colors.accentText, maxLines = 1) }
    Rest(route, short)
}

@Composable
private fun Rest(route: Route, short: Boolean = false) {
    val text = listOfNotNull(route.duration, route.remaining.takeIf { !short || route.duration == null }).joinToString(" · ")
    if (text.isNotEmpty()) Words(text, size = 16, color = DeckTheme.colors.muted, maxLines = 1)
}

/** The user's map apps first, in the order of their card. A [small] card has no room for one beside the way to allow. */
@Composable
private fun NoRoute(actions: CardActions, small: Boolean) {
    val access by actions.notificationAccess.collectAsStateWithLifecycle()
    val apps by actions.apps.collectAsStateWithLifecycle()
    val maps = (actions.mapApps + MAP_APPS).distinct().mapNotNull { name -> apps.find { it.packageName == name } }.take(2)
    val ways = maps.map { Way(DeckIcon.NAVIGATE, it.name) { actions.openApp(it.packageName) } }
    val allow = Way(DeckIcon.SETTINGS, stringResource(R.string.how_to_allow), actions::showPermissions)
    Notice(
        DeckIcon.PIN, stringResource(if (access) R.string.navigation_none else R.string.navigation_no_access), actions,
        *(if (access) ways else listOf(allow) + ways.take(if (small) 0 else 1)).toTypedArray(),
    )
}

private val Turn.icon
    get() = when (this) {
        Turn.STRAIGHT -> DeckIcon.STRAIGHT
        Turn.LEFT -> DeckIcon.TURN_LEFT
        Turn.RIGHT -> DeckIcon.TURN_RIGHT
        Turn.SLIGHT_LEFT -> DeckIcon.KEEP_LEFT
        Turn.SLIGHT_RIGHT -> DeckIcon.KEEP_RIGHT
        Turn.SHARP_LEFT -> DeckIcon.SHARP_LEFT
        Turn.SHARP_RIGHT -> DeckIcon.SHARP_RIGHT
        Turn.U_TURN -> DeckIcon.U_TURN
        Turn.ROUNDABOUT -> DeckIcon.ROUNDABOUT
        Turn.ROUNDABOUT_LEFT -> DeckIcon.ROUNDABOUT_LEFT
        Turn.ROUNDABOUT_RIGHT -> DeckIcon.ROUNDABOUT_RIGHT
        Turn.ARRIVE -> DeckIcon.DESTINATION
    }
