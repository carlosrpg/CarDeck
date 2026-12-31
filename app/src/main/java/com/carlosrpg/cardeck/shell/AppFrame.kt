package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.AppCard
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.AppHeader
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.press
import com.carlosrpg.cardeck.window.AppReport
import com.carlosrpg.cardeck.window.Outcome
import kotlinx.coroutines.delay

/** An app's own icon, [size] units wide. */
@Composable
fun AppIcon(app: String, size: Int, modifier: Modifier = Modifier) {
    val apps = LocalContext.current.deck.apps
    val all by apps.installed.collectAsStateWithLifecycle()
    val icon = all.find { it.packageName == app }?.icon
    if (icon == null) Glyph(DeckIcon.APPS, modifier, size = size) else Image(icon, null, modifier.size(size.dp))
}

/** An app's own name; null until the list is read. */
@Composable
private fun knownName(app: String): String? {
    val all by LocalContext.current.deck.apps.installed.collectAsStateWithLifecycle()
    return all.find { it.packageName == app }?.name ?: app.takeIf { all.isNotEmpty() }
}

@Composable
fun appName(app: String) = knownName(app) ?: stringResource(R.string.app_some)

/** Without a name of its own, that of its first app that is installed. */
@Composable
fun AppCard.title() = name ?: when (id) {
    AppCardId.NAV.id -> stringResource(R.string.app_card_nav)
    AppCardId.VIDEO.id -> stringResource(R.string.app_card_video)
    else -> {
        val all by LocalContext.current.deck.apps.installed.collectAsStateWithLifecycle()
        apps.firstNotNullOfOrNull { app -> all.find { it.packageName == app }?.name } ?: stringResource(R.string.app_card)
    }
}

/**
 * On an app's window: the picture's cover while only the sound may go on, then the header, which names it and opens its options, and the
 * corners of a card. [hold]: what a finger that stays on the header does. The header also
 * keeps touches from the title bar that Android may draw there, which would enlarge, drag or close it.
 */
internal fun overApp(
    service: DeckService, state: DeckState, app: String, bounds: PxRect, report: AppReport?, hold: Modifier,
): List<Over> {
    val card = state.spots.find { it.app == app }?.card as AppCardId?
    val absent = report != null && report.bounds == null
    val quiet = state.isQuiet(app) && !absent
    val header = service.frame.header(bounds)
    val whole = bounds.copy(top = header.top)
    val size = (CORNER * service.frame.unit).toInt()
    val bottom = PxRect(bounds.left, bounds.bottom - size, bounds.left + size, bounds.bottom)
    val corners = if (absent) emptyList() else listOf(bottom, bottom.copy(left = bounds.right - size, right = bounds.right))
    // Above whatever has come over the app since: a new name puts them there.
    val name = app + (if (quiet) " quiet" else "") + (if (absent) " absent" else "")
    val cover = Over("cover $app", bounds.butOneLine()) { Quiet { service.controller.send(DeckEvent.AskVideo) } }
    return listOfNotNull(cover.takeIf { quiet }) +
        Over("header $name", header) { OnWallpaper { Header(service, state, app, card, hold) } } +
        corners.mapIndexed { i, r -> Over("corner $i $name", r, touchable = false) { Corner(whole) } }
}

/** The roundest card's corner, in units. */
private const val CORNER = 38

@Composable
internal fun Header(service: DeckService, state: DeckState, app: String, card: AppCardId?, hold: Modifier) {
    val label = card?.let(state.config::appCard)?.let { stringResource(R.string.app_change, it.title()) }
    AppHeader(
        { AppIcon(app, 28) }, appName(app), label ?: stringResource(R.string.app_options, appName(app)),
        (if (card == null) Modifier else hold).fillMaxWidth().height((service.frame.headerHeight / service.frame.unit).dp),
        mirrored = state.config.driverSide == DriverSide.RIGHT,
        onBack = { service.controller.send(DeckEvent.LeaveCentre); Unit }.takeIf { card == null || state.zoom != null },
    ) { service.controller.send(DeckEvent.ToggleSheet(Sheet.Switcher(card))) }
}

/** The wallpaper outside the card's shape, which the app's window [card] does not have. */
@Composable
private fun Corner(card: PxRect) {
    val at = LocalPlace.current.bounds
    val shape = DeckTheme.style.card
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val outline = shape.createOutline(Size(card.width.toFloat(), card.height.toFloat()), layoutDirection, this)
            val path = Path().apply {
                addOutline(outline)
                translate(Offset((card.left - at.left).toFloat(), (card.top - at.top).toFloat()))
            }
            onDrawWithContent { clipPath(path, ClipOp.Difference) { this@onDrawWithContent.drawContent() } }
        },
    ) { OnWallpaper {} }
}

@Composable
private fun Quiet(onVideo: () -> Unit) {
    val colors = DeckTheme.window
    // Takes every touch: the video's own controls would show it again.
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.back).pointerInput(Unit) { detectTapGestures { } }.padding(Space.card)) {
        val roomy = maxHeight >= 260.dp
        Column(Modifier.fillMaxSize(), spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (roomy) Glyph(DeckIcon.MUSIC, size = 88, color = colors.text)
            // In the smallest cards the button takes its height first.
            Words(
                stringResource(R.string.video_quiet), Modifier.weight(1f, fill = false), 19, color = colors.text, align = TextAlign.Center,
            )
            BigButton(stringResource(R.string.video_again), onClick = onVideo)
        }
    }
}

/**
 * The installed apps of [card] side by side under its header, then "enlarge", which stays in place while more than fit scroll. A tap
 * outside closes it.
 */
@Composable
internal fun Switcher(service: DeckService, state: DeckState, card: AppCardId?) {
    val spot = state.spots.find { it.card == card } ?: return
    val def = card?.let(state.config::appCard)
    val apps = def?.apps?.filter { it in state.installed } ?: listOfNotNull(spot.app)
    val frame = service.frame
    val at = frame.cell(spot.cell)
    val places = apps.size + 1
    val centre = frame.centre
    // A narrow card has no space for the names: the strip may be wider than it.
    val width = maxOf(at.width / frame.unit - 20, places * 124f + 20).coerceAtMost(centre.width / frame.unit - 20)
    val left = ((at.left - centre.left) / frame.unit + 10).coerceAtMost(centre.width / frame.unit - 10 - width)
    val each = maxOf((width - 20 - 8 * apps.size) / places, 116f)
    // The app that is on may be one of those that do not fit.
    val first = with(LocalDensity.current) { ((each + 8).dp * apps.indexOf(spot.app).coerceAtLeast(0)).roundToPx() }
    val scroll = rememberScrollState(first)
    val colors = DeckTheme.window
    Row(
        Modifier.offset(left.dp, ((at.top - centre.top + frame.headerHeight) / frame.unit + 6).dp).width(width.dp)
            .background(colors.back, RoundedCornerShape(24.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(10.dp),
        spacedBy(8.dp),
    ) {
        val send = service.controller::send
        val height = if (apps.all { card == null || state.canShow(card, it) }) 88.dp else 108.dp
        Row(Modifier.weight(1f).horizontalScroll(scroll), spacedBy(8.dp)) {
            apps.forEach { app ->
                val free = card == null || state.canShow(card, app)
                Option(
                    appName(app), Modifier.width(each.dp).height(height), app == spot.app, free,
                    if (free) null else stringResource(R.string.app_in_other_card), { AppIcon(app, 34) },
                ) { if (card == null) send(DeckEvent.CloseSheet) else send(DeckEvent.Choose(card, app)) }
            }
        }
        val zoomed = card == null || state.zoom != null
        val text = when {
            card == null -> R.string.back_to_layout
            zoomed -> R.string.reduce
            else -> R.string.enlarge
        }
        Option(
            stringResource(text), Modifier.width(each.dp).height(height), selected = false, enabled = true, null,
            { Glyph(if (zoomed) DeckIcon.REDUCE else DeckIcon.ENLARGE, size = 30) },
        ) { send(if (card == null) DeckEvent.LeaveCentre else DeckEvent.Zoom(card)) }
    }
}

@Composable
private fun Option(
    name: String, modifier: Modifier, selected: Boolean, enabled: Boolean, why: String?,
    picture: @Composable () -> Unit, onClick: () -> Unit,
) {
    val colors = DeckTheme.window
    val fill = if (selected) DeckTheme.colors.accent else Color(0x22888888)
    CompositionLocalProvider(LocalContentColor provides if (selected) DeckTheme.colors.onAccent else colors.text) {
        Column(
            modifier.press(RoundedCornerShape(16.dp), fill, enabled, Role.RadioButton, selected, onClick)
                .padding(4.dp),
            spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.alpha(if (enabled) 1f else .4f)) { picture() }
            Words(name, size = TextSize.SMALL, bold = true, align = TextAlign.Center, maxLines = 1)
            why?.let { Words(it, size = TextSize.SMALL, align = TextAlign.Center, maxLines = 2) }
        }
    }
}

// In the place of an app

@Composable
private fun Notice(app: String?, text: String, buttons: @Composable () -> Unit) = DeckCard(
    // Opaque: the backdrop says something else in the same place.
    Modifier.fillMaxSize().background(DeckTheme.colors.solid, DeckTheme.style.card),
) {
    // The header is over the top of an app's.
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = if (app == null) 0.dp else 44.dp)) {
        // In a small card three lines and two buttons need all of it, and the header has the icon too.
        val roomy = maxHeight >= 290.dp
        Column(Modifier.fillMaxSize(), spacedBy(Space.gap, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (roomy) app?.let { AppIcon(it, 56) }
            Words(text, size = 20, align = TextAlign.Center)
            buttons()
        }
    }
}

/** In the place of an app until its window is there. */
@Composable
internal fun OpeningCard(app: String, modifier: Modifier) = DeckCard(modifier.background(DeckTheme.colors.solid, DeckTheme.style.card)) {
    var step by remember { mutableIntStateOf(0) }
    // In steps: a smooth movement would draw all the time, while the app needs the graphics.
    LaunchedEffect(Unit) {
        while (true) {
            delay(STEP_MS)
            step = (step + 1) % 3
        }
    }
    val name = knownName(app)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val roomy = maxHeight >= 180.dp
        Column(Modifier.fillMaxSize(), spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            if (roomy) AppIcon(app, 72)
            Words(
                if (name == null) stringResource(R.string.app_opening_some) else stringResource(R.string.app_opening, name),
                size = 22, align = TextAlign.Center,
            )
            Row(horizontalArrangement = spacedBy(10.dp)) {
                repeat(3) { Box(Modifier.size(10.dp).alpha(if (it == step) 1f else .3f).background(DeckTheme.colors.accent, CircleShape)) }
            }
        }
    }
}

private const val STEP_MS = 500L

/** An app that was asked to come and is not in its place, and what can be done about it. */
@Composable
internal fun Missing(service: DeckService, state: DeckState, report: AppReport) {
    val text = when (report.outcome) {
        Outcome.ON_CLUSTER -> R.string.app_on_cluster
        Outcome.TIMED_OUT -> R.string.app_not_opened
        Outcome.NOT_INSTALLED -> R.string.app_gone
        else -> R.string.app_not_here
    }
    val whole = state.spots.size == 1
    Notice(report.app, stringResource(text, appName(report.app))) {
        when {
            report.outcome == Outcome.TIMED_OUT -> FlowRow(
                horizontalArrangement = spacedBy(Space.gap, Alignment.CenterHorizontally), verticalArrangement = spacedBy(Space.gap),
            ) {
                BigButton(stringResource(R.string.try_again), main = true) { service.retry() }
                val card = state.spots.find { it.app == report.app }?.card as AppCardId?
                val name = card?.let(state.config::appCard)?.title().orEmpty()
                BigButton(stringResource(R.string.app_choose_other)) {
                    state.otherApp(report.app, card, name).forEach(service.controller::send)
                }
            }
            // Opening it here would take it from the cluster.
            report.outcome == Outcome.ON_CLUSTER || report.outcome == Outcome.NOT_INSTALLED -> Unit
            whole -> BigButton(stringResource(R.string.open_full_screen), main = true) { service.openWhole(report.app) }
            else -> BigButton(stringResource(R.string.open_in_centre), main = true) { service.openApp(report.app) }
        }
    }
}

/** An app that was closed. */
@Composable
internal fun Gone(service: DeckService, app: String, onOpen: () -> Unit) =
    Notice(app, stringResource(R.string.app_closed, appName(app))) {
        BigButton(stringResource(R.string.open), main = true, onClick = onOpen)
    }

/** An app card none of whose apps can be shown. */
@Composable
internal fun Empty(service: DeckService, state: DeckState, card: AppCardId) = Notice(
    null, stringResource(R.string.app_card_empty, state.config.appCard(card)?.title().orEmpty()),
) {
    if (state.config.appCard(card)?.apps.orEmpty().any { it in state.installed }) {
        BigButton(stringResource(R.string.app_card_apps), main = true) {
            service.controller.send(DeckEvent.ToggleSheet(Sheet.Switcher(card)))
        }
    } else {
        val name = state.config.appCard(card)?.title().orEmpty()
        BigButton(stringResource(R.string.app_choose), main = true) { state.otherApp("", card, name).forEach(service.controller::send) }
    }
    // It has no header.
    if (state.zoom != null) BigButton(stringResource(R.string.back_to_layout)) { service.controller.send(DeckEvent.LeaveCentre) }
}
