package com.carlosrpg.cardeck.cards

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.media.MediaCommand
import com.carlosrpg.cardeck.media.MediaState
import com.carlosrpg.cardeck.media.Track
import com.carlosrpg.cardeck.media.positionAt
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Heading
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.ProgressLine
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press
import kotlinx.coroutines.delay

/** What plays, and its buttons: a strip when it is one cell high, or two and not wide. A tap beside them opens the app that plays. */
@Composable
internal fun MediaCard(actions: CardActions) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val state by actions.media.collectAsStateWithLifecycle()
    val apps by actions.apps.collectAsStateWithLifecycle()
    val track = state.track ?: return@BoxWithConstraints Silence(actions, state, maxHeight < 130.dp)
    val app = track.app?.takeIf { name -> apps.any { it.packageName == name } }
    val open = stringResource(R.string.media_open, track.source)
    val card = Modifier.fillMaxSize().then(
        if (app == null) Modifier else {
            Modifier.semantics { onClick(open, null) }.press(DeckTheme.style.card, Color.Transparent) { actions.openApp(app) }
        },
    )
    val mine = actions.driver == DriverSide.LEFT
    when {
        maxHeight < 130.dp || maxHeight < 200.dp && maxWidth < 640.dp -> DeckCard(card, BuiltinCard.MEDIA, padding = PaddingValues(0.dp)) {
            val roomy = this@BoxWithConstraints.maxHeight >= 100.dp
            if (this@BoxWithConstraints.maxWidth < 440.dp) TwoLines(track, actions, Modifier.weight(1f)) else {
                OneLine(track, actions, roomy, this@BoxWithConstraints.maxHeight >= 150.dp, mine, Modifier.weight(1f))
            }
            Progress(track)
        }
        maxHeight < 200.dp -> DeckCard(card, BuiltinCard.MEDIA) {
            Row(Modifier.fillMaxSize(), spacedBy(20.dp), Alignment.CenterVertically) {
                val art = @Composable { Cover(track, Modifier.size(this@BoxWithConstraints.maxHeight - Space.card * 2)) }
                val buttons = @Composable { Transport(track, actions, Modifier.width(244.dp).height(84.dp)) }
                if (mine) buttons() else art()
                Column(Modifier.weight(1f), spacedBy(3.dp)) {
                    Source(track)
                    Name(track, TextSize.TITLE)
                    Artist(track)
                    Progress(track, Modifier.padding(top = 6.dp), times = true)
                }
                if (mine) art() else buttons()
            }
        }
        maxWidth >= maxHeight * 1.9f -> DeckCard(card, BuiltinCard.MEDIA) {
            val side = minOf(this@BoxWithConstraints.maxHeight - Space.card * 2, this@BoxWithConstraints.maxWidth * .42f)
            Row(Modifier.fillMaxSize(), spacedBy(18.dp), Alignment.CenterVertically) {
                if (!mine) Cover(track, Modifier.size(side))
                Column(Modifier.weight(1f).fillMaxHeight(), spacedBy(4.dp)) {
                    Column(Modifier.weight(1f), spacedBy(3.dp, Alignment.CenterVertically)) {
                        Source(track)
                        Name(track, TextSize.TITLE, 2)
                        Artist(track)
                    }
                    Progress(track, Modifier.padding(vertical = 4.dp), times = true)
                    Transport(track, actions, Modifier.fillMaxWidth().height(64.dp))
                }
                if (mine) Cover(track, Modifier.size(side))
            }
        }
        else -> {
            // The narrowest needs its whole width for three buttons.
            val narrow = maxWidth < 200.dp
            val padding = if (narrow) PaddingValues(8.dp, 14.dp) else PaddingValues(Space.card)
            DeckCard(card, BuiltinCard.MEDIA, padding = padding) {
                Upright(track, actions, narrow, mine)
            }
        }
    }
}

/** The cover over the texts when there is room for a large one, otherwise beside them; the buttons as wide as the card. */
@Composable
private fun Upright(track: Track, actions: CardActions, narrow: Boolean, mine: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val inside = if (narrow) Modifier.padding(horizontal = 6.dp) else Modifier
    val above = narrow || maxHeight >= 290.dp
    val side = minOf(maxHeight - 116.dp, maxWidth * .44f)
    Column(Modifier.fillMaxSize(), spacedBy(if (narrow) 6.dp else 10.dp)) {
        if (above) {
            Box(Modifier.weight(1f).fillMaxWidth().then(inside), Alignment.Center) {
                val wide = this@BoxWithConstraints.maxWidth > 320.dp
                Cover(track, if (wide) Modifier.size(this@BoxWithConstraints.maxHeight - 176.dp) else Modifier.fillMaxSize())
                // Over the cover, or the three would not be large enough to touch. A near miss does nothing.
                if (narrow) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }, Alignment.Center) {
                    Play(track, actions, Modifier.size(84.dp, 60.dp))
                }
            }
            Column(inside) {
                if (!narrow) Source(track)
                Name(track, if (narrow) 18 else 24, 2)
                if (track.artist != null) Artist(track) else if (narrow) Source(track)
            }
        } else {
            Row(Modifier.weight(1f), spacedBy(12.dp), Alignment.CenterVertically) {
                if (!mine) Cover(track, Modifier.size(side))
                Column(Modifier.weight(1f), spacedBy(2.dp)) {
                    Source(track)
                    Name(track, 22, 2)
                    Artist(track)
                }
                if (mine) Cover(track, Modifier.size(side))
            }
        }
        Progress(track, inside, times = !narrow)
        Transport(track, actions, Modifier.fillMaxWidth().height(if (narrow) 56.dp else 62.dp), play = !narrow)
    }
}

/** The strip: thin, but its buttons are as high as it is. */
@Composable
private fun OneLine(track: Track, actions: CardActions, roomy: Boolean, tall: Boolean, mine: Boolean, modifier: Modifier) =
    Row(
        modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = if (roomy) 10.dp else 8.dp),
        spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        val art = @Composable { Cover(track, Modifier.size(if (roomy) 84.dp else 58.dp)) }
        val buttons = @Composable {
            Transport(track, actions, Modifier.width(if (roomy) 232.dp else 200.dp).fillMaxHeight().heightIn(max = 92.dp))
        }
        if (mine) buttons() else art()
        Column(Modifier.weight(1f)) {
            if (tall) Source(track)
            Name(track, if (roomy) 22 else 20, if (roomy) 2 else 1)
            Artist(track, withSource = !tall)
        }
        if (mine) art() else buttons()
    }

/** A strip too short for the names beside the buttons. */
@Composable
private fun TwoLines(track: Track, actions: CardActions, modifier: Modifier) =
    Column(modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp), spacedBy(4.dp)) {
        Row(Modifier.weight(1f), spacedBy(8.dp), Alignment.CenterVertically) {
            Cover(track, Modifier.size(34.dp))
            Heading(track.title ?: track.source, Modifier.weight(1f, fill = false), 19, maxLines = 1)
            track.artist?.let {
                Words(it, Modifier.weight(.7f, fill = false), TextSize.SMALL, color = DeckTheme.colors.muted, maxLines = 1)
            }
        }
        Transport(track, actions, Modifier.fillMaxWidth().height(52.dp))
    }

@Composable
private fun Source(track: Track) {
    // The radio has no title but its own name.
    if (track.title != track.source) Words(track.source, size = TextSize.SMALL, color = DeckTheme.colors.muted, maxLines = 1)
}

@Composable
private fun Name(track: Track, size: Int, lines: Int = 1) = Heading(track.title ?: track.source, size = size, maxLines = lines)

@Composable
private fun Artist(track: Track, withSource: Boolean = false) {
    val text = listOfNotNull(track.artist, track.source.takeIf { withSource && it != track.title }).joinToString(" · ")
    if (text.isNotEmpty()) Words(text, size = if (withSource) 16 else TextSize.BODY, color = DeckTheme.colors.muted, maxLines = 1)
}

/** Previous, play or pause unless it is elsewhere, next. A near miss between them does nothing, instead of opening the app. */
@Composable
private fun Transport(track: Track, actions: CardActions, modifier: Modifier, play: Boolean = true) =
    Row(modifier.pointerInput(Unit) { detectTapGestures { } }, spacedBy(8.dp), Alignment.CenterVertically) {
        val button = Modifier.weight(1f).fillMaxHeight()
        IconButton(
            DeckIcon.PREVIOUS, stringResource(R.string.media_previous), button, enabled = MediaCommand.PREVIOUS in track.takes,
        ) { actions.command(MediaCommand.PREVIOUS) }
        if (play) Play(track, actions, Modifier.weight(1.2f).fillMaxHeight())
        IconButton(
            DeckIcon.NEXT, stringResource(R.string.media_next), button, enabled = MediaCommand.NEXT in track.takes,
        ) { actions.command(MediaCommand.NEXT) }
    }

@Composable
private fun Play(track: Track, actions: CardActions, modifier: Modifier) {
    val main = if (track.playing) MediaCommand.PAUSE else MediaCommand.PLAY
    IconButton(
        if (track.playing) DeckIcon.PAUSE else DeckIcon.PLAY,
        stringResource(if (track.playing) R.string.media_pause else R.string.media_play), modifier,
        main = true, enabled = main in track.takes, size = 32, shape = DeckTheme.style.play,
    ) { actions.command(main) }
}

/** Nothing for what has no end, a live stream or the radio: an empty line would pass for the start. */
@Composable
private fun Progress(track: Track, modifier: Modifier = Modifier, times: Boolean = false) {
    val lifecycle = LocalLifecycleOwner.current
    val at by produceState(track.positionAt(SystemClock.elapsedRealtime()), track) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                value = track.positionAt(SystemClock.elapsedRealtime())
                delay(1_000)
            } while (track.playing)
        }
    }
    val end = track.durationMs
    val now = at
    if (end == null || now == null) return Spacer(modifier.height(6.dp))
    Column(modifier, spacedBy(2.dp)) {
        ProgressLine(now.toFloat() / end)
        if (times) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            listOf(now, end).forEach { Words(lengthText(it), size = TextSize.SMALL, color = DeckTheme.colors.muted, maxLines = 1) }
        }
    }
}

/** The cover, or the skin's own record when there is none. */
@Composable
private fun Cover(track: Track, modifier: Modifier) {
    val shape = DeckTheme.style.art
    val art = track.art
    if (art != null) return Image(art, null, modifier.clip(shape), contentScale = ContentScale.Crop)
    val colors = DeckTheme.colors
    Spacer(
        modifier.clip(shape).background(colors.artBack).drawBehind {
            val r = size.minDimension
            fun half(radius: Float, right: Boolean, color: Color) =
                drawArc(color, if (right) -90f else 90f, 180f, true, center - Offset(radius, radius), Size(radius * 2, radius * 2))
            half(r * .27f, false, colors.artSecond)
            half(r * .4f, true, colors.artMain)
            drawCircle(colors.artBack, r * .11f)
        },
    )
}

@Composable
private fun Silence(actions: CardActions, state: MediaState, low: Boolean) = DeckCard(
    Modifier.fillMaxSize(), BuiltinCard.MEDIA, padding = PaddingValues(if (low) 9.dp else Space.card),
) {
    val access by actions.notificationAccess.collectAsStateWithLifecycle()
    val apps by actions.apps.collectAsStateWithLifecycle()
    val last = apps.find { it.packageName == state.lastApp }
    val allow = Way(DeckIcon.SETTINGS, stringResource(R.string.how_to_allow), actions::showPermissions).takeIf { !access }
    val open = last?.let { Way(DeckIcon.PLAY, stringResource(R.string.media_open, it.name)) { actions.openApp(it.packageName) } }
    val text = when {
        !access -> R.string.media_no_access
        state.carSilent -> R.string.media_car_silent
        else -> R.string.media_nothing
    }
    Notice(DeckIcon.MUSIC, stringResource(text), actions, *listOfNotNull(allow ?: open).toTypedArray())
}
