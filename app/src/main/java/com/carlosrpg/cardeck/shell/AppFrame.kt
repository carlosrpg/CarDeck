package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.AppCard
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.AppChip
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

/** An app's own icon, [size] units wide. */
@Composable
fun AppIcon(app: String, size: Int, modifier: Modifier = Modifier) {
    val apps = LocalContext.current.deck.apps
    val all by apps.installed.collectAsStateWithLifecycle()
    val icon = all.find { it.packageName == app }?.icon
    if (icon == null) Glyph(DeckIcon.APPS, modifier, size = size) else Image(icon, null, modifier.size(size.dp))
}

/** An app's own name; its package until the list is read. */
@Composable
fun appName(app: String): String {
    val all by LocalContext.current.deck.apps.installed.collectAsStateWithLifecycle()
    return all.find { it.packageName == app }?.name ?: app
}

@Composable
fun AppCard.title() = name ?: when (id) {
    AppCardId.NAV.id -> stringResource(R.string.app_card_nav)
    AppCardId.VIDEO.id -> stringResource(R.string.app_card_video)
    else -> stringResource(R.string.app_card)
}

/** On an app's window: the picture's cover while only the sound may go on, then the chip that names it and opens its options. */
internal fun overApp(service: DeckService, state: DeckState, app: String, bounds: PxRect, report: AppReport?): List<Over> {
    val card = state.spots.find { it.app == app }?.card as AppCardId?
    val unit = service.frame.unit
    fun u(units: Int) = (units * unit).toInt()
    val absent = report != null && report.bounds == null
    val quiet = state.isQuiet(app) && !absent
    val named = bounds.width > u(480)
    // Below the title bar that Android may draw on a freeform window, whose buttons the chip must not cover.
    val top = bounds.top + u(8) + (CAPTION_DP * service.resources.displayMetrics.density).toInt()
    val right = bounds.right - u(14)
    // Above whatever has come over the app since: a new name puts it there.
    val name = "chip $app" + (if (quiet) " quiet" else "") + (if (absent) " absent" else "")
    val chip = Over(name, PxRect(right - u(if (named) 210 else 96), top, right, top + u(60))) { Chip(service, state, app, card, named) }
    return if (quiet) listOf(Over("quiet $app", bounds.butOneLine()) { Quiet() }, chip) else listOf(chip)
}

/** A freeform window's title bar on Android 11, 57 pixels on the emulator's 216 dpi. */
private const val CAPTION_DP = 42

@Composable
private fun Chip(service: DeckService, state: DeckState, app: String, card: AppCardId?, named: Boolean) {
    val def = card?.let(state.config::appCard)
    val label = def?.let { stringResource(R.string.app_change, it.title()) } ?: stringResource(R.string.app_options, appName(app))
    AppChip(
        { AppIcon(app, 28) }, appName(app).takeIf { named }, label, Modifier.fillMaxSize(), many = (def?.apps?.size ?: 1) > 1,
    ) { service.controller.send(DeckEvent.ToggleSheet(Sheet.Switcher(card))) }
}

@Composable
private fun Quiet() {
    val colors = DeckTheme.window
    Column(
        // Takes every touch: the video's own controls would show it again.
        Modifier.fillMaxSize().background(colors.back).pointerInput(Unit) { detectTapGestures { } }.padding(Space.card),
        spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Glyph(DeckIcon.MUSIC, size = 88, color = colors.text)
        Words(stringResource(R.string.video_quiet), size = 19, color = colors.text, align = TextAlign.Center)
    }
}

/** The apps of [card] side by side over its top, then "full screen"; for the app in the centre only the way back. */
@Composable
internal fun Switcher(service: DeckService, state: DeckState, card: AppCardId?) {
    val spot = state.spots.find { it.card == card } ?: return
    val def = card?.let(state.config::appCard)
    val apps = def?.apps ?: listOfNotNull(spot.app)
    val frame = service.frame
    val at = frame.cell(spot.cell)
    val places = apps.size + 1
    val centre = frame.centre
    // A narrow card has no space for the names: the strip may be wider than it.
    val width = maxOf(at.width / frame.unit - 20, places * 124f + 20).coerceAtMost(centre.width / frame.unit - 20)
    val left = ((at.left - centre.left) / frame.unit + 10).coerceAtMost(centre.width / frame.unit - 10 - width)
    val colors = DeckTheme.window
    Row(
        Modifier.offset(left.dp, ((at.top - centre.top) / frame.unit + 10).dp).width(width.dp)
            .background(colors.back, RoundedCornerShape(24.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(10.dp),
        spacedBy(8.dp),
    ) {
        val send = service.controller::send
        apps.forEach { app ->
            val free = card == null || state.canShow(card, app)
            val why = if (app in state.installed) R.string.app_in_other_card else R.string.app_not_installed
            Option(
                appName(app).takeIf { it != app } ?: app.substringAfterLast('.'), Modifier.weight(1f), app == spot.app, free,
                if (free) null else stringResource(why), { AppIcon(app, 34) },
            ) { if (card == null) send(DeckEvent.CloseSheet) else send(DeckEvent.Choose(card, app)) }
        }
        val zoomed = card == null || state.zoom != null
        val text = when {
            card == null -> R.string.back_to_layout
            zoomed -> R.string.reduce
            else -> R.string.enlarge
        }
        Option(
            stringResource(text), Modifier.weight(1f), selected = false, enabled = true, null,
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
    val fill = if (selected) colors.route else Color(0x22888888)
    CompositionLocalProvider(LocalContentColor provides if (selected) colors.onRoute else colors.text) {
        Column(
            modifier.height(if (why == null) 88.dp else 108.dp)
                .press(RoundedCornerShape(16.dp), fill, enabled, Role.RadioButton, selected, onClick)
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
private fun Notice(app: String?, text: String, buttons: @Composable () -> Unit) = DeckCard(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize(), spacedBy(Space.gap, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        app?.let { AppIcon(it, 56) }
        Words(text, size = 20, align = TextAlign.Center)
        buttons()
    }
}

/** An app that was asked to come and is not in its place, and what can be done about it. */
@Composable
internal fun Missing(service: DeckService, state: DeckState, report: AppReport) {
    val text = when (report.outcome) {
        Outcome.ON_CLUSTER -> R.string.app_on_cluster
        Outcome.TIMED_OUT -> R.string.app_slow
        Outcome.NOT_INSTALLED -> R.string.app_gone
        else -> R.string.app_not_here
    }
    val whole = state.spots.size == 1
    Notice(report.app, stringResource(text, appName(report.app))) {
        when {
            report.outcome == Outcome.TIMED_OUT -> BigButton(stringResource(R.string.try_again), main = true) { service.retry() }
            // Opening it here would take it from the cluster.
            report.outcome == Outcome.ON_CLUSTER || report.outcome == Outcome.NOT_INSTALLED -> Unit
            whole -> BigButton(stringResource(R.string.open_full_screen), main = true) { service.openFullScreen(report.app) }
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
internal fun Empty(service: DeckService, card: AppCardId, config: DeckConfig) = Notice(
    null, stringResource(R.string.app_card_empty, config.appCard(card)?.title().orEmpty()),
) {
    BigButton(stringResource(R.string.app_card_apps), main = true) {
        service.controller.send(DeckEvent.ToggleSheet(Sheet.Switcher(card)))
    }
}
