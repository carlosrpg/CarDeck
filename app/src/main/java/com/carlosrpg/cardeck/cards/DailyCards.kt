package com.carlosrpg.cardeck.cards

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Numeral
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.delay

/** The minute it is. Looked at every second, so that all the clocks of the deck change together, also when the time is set. */
@Composable
fun now(): LocalDateTime {
    fun minute() = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
    val lifecycle = LocalLifecycleOwner.current
    val now by produceState(minute()) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = minute()
                delay(1_000)
            }
        }
    }
    return now
}

/** The time as large as the card allows, over the day and, when it is known, the weather. */
@Composable
internal fun ClockCard(actions: CardActions) = DeckCard(Modifier.fillMaxSize(), BuiltinCard.CLOCK) {
    val now = now()
    val weather by actions.weather.collectAsStateWithLifecycle()
    val forecast = weather.forecast
    val locale = Locale.getDefault()
    val time = timeText(now, DateFormat.is24HourFormat(LocalContext.current), locale)
    val weekday = dateText(now, "EEEE", locale)
    val date = dateText(now, DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Five characters are 2.6 times as wide as their size, in the widest digits.
        val oneLine = maxWidth >= 300.dp
        val size = minOf(maxWidth.value / 2.65f, (maxHeight.value - if (forecast == null) 60 else 124) / 1.05f).toInt()
        Column(Modifier.fillMaxSize(), spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Numeral(time, size)
            val muted = DeckTheme.colors.muted
            val line = Modifier.fillMaxWidth()
            if (oneLine) {
                FittedWords("$weekday, $date", line, 20, color = muted, align = TextAlign.Center)
            } else {
                FittedWords(weekday, line, 20, bold = true, align = TextAlign.Center)
                FittedWords(date, line, color = muted, align = TextAlign.Center)
            }
            if (forecast != null) Row(line.padding(top = 6.dp), spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                SkyArt(forecast.sky, forecast.isDay, 48.dp, label = stringResource(forecast.sky.label))
                Numeral("${forecast.tempC}°", 28)
                if (oneLine) Column {
                    Words(stringResource(forecast.sky.label), size = 16, maxLines = 1)
                    forecast.today()?.let { Words(range(it), size = 16, color = muted, maxLines = 1) }
                }
            }
        }
    }
}

/** The user's apps, and while there is space for one more, the way to choose them. More than fit scroll. */
@Composable
internal fun FavouritesCard(actions: CardActions) = DeckCard(Modifier.fillMaxSize(), BuiltinCard.FAVOURITES) {
    val all by actions.apps.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 10.dp
        val across = ((maxWidth + gap) / (100.dp + gap)).toInt().coerceAtLeast(1)
        val down = ((maxHeight + gap) / (90.dp + gap)).toInt().coerceAtLeast(1)
        val places = across * down
        val apps = favouriteApps(all, actions.favourites) { it.packageName }
        // With none chosen these are only the first installed: a full card would not say that they can be chosen.
        val shown = if (actions.favourites.isEmpty()) apps.take(places - 1) else apps
        val more = all.isNotEmpty() && shown.size < places
        // A few share the whole card.
        val count = (shown.size + if (more) 1 else 0).coerceIn(1, places)
        val rows = (count + across - 1) / across
        val height = (maxHeight - gap * (rows - 1)) / rows
        val choose = stringResource(R.string.favourites_choose)
        val names = shown.map { it.name } + choose
        LazyVerticalGrid(
            GridCells.Fixed((count + rows - 1) / rows), Modifier.fillMaxSize(), verticalArrangement = spacedBy(gap), horizontalArrangement = spacedBy(gap),
        ) {
            items(shown, { it.packageName }) { app ->
                AppTile(app.name, names, app.icon, DeckIcon.APPS, Modifier.fillMaxWidth().height(height)) {
                    actions.openApp(app.packageName)
                }
            }
            if (more) item {
                AppTile(choose, names, null, DeckIcon.STAR, Modifier.fillMaxWidth().height(height), actions::chooseFavourites)
            }
        }
    }
}

@Composable
private fun AppTile(
    name: String, names: List<String>, picture: ImageBitmap?, icon: DeckIcon, modifier: Modifier, onClick: () -> Unit,
) = BoxWithConstraints(
    modifier.press(DeckTheme.style.tile, DeckTheme.colors.button, onClick = onClick).padding(horizontal = 9.dp, vertical = 7.dp),
) {
    // What two lines of text leave.
    val size = (maxHeight - 46.dp).coerceIn(32.dp, 56.dp)
    Column(Modifier.fillMaxSize(), spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (picture == null) Glyph(icon, size = size.value.toInt() - 4) else Image(picture, null, Modifier.size(size))
        FittedWords(
            name, Modifier.height(40.dp).fillMaxWidth(), 16, maxLines = 2, bold = true, align = TextAlign.Center, alike = names,
        )
    }
}
