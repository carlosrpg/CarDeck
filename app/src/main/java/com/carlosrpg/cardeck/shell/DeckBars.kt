package com.carlosrpg.cardeck.shell

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.FAN_RANGE
import com.carlosrpg.cardeck.car.TEMP_RANGE
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.Unread
import com.carlosrpg.cardeck.cards.dateText
import com.carlosrpg.cardeck.cards.now
import com.carlosrpg.cardeck.cards.timeText
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Layout
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.theme.DeckBar
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.Pager
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Stepper
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.update.UpdateDot
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the strip asks Android for, every few seconds. */
private class Status(val phone: Boolean, val wifi: Boolean)

@Composable
fun Strip(service: DeckService, state: DeckState) = OnWallpaper {
    val lifecycle = LocalLifecycleOwner.current
    val status by produceState(Status(phone = false, wifi = false), service) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // Android can take its time to answer.
                value = withContext(Dispatchers.IO) { statusOf(service) }
                delay(5_000)
            }
        }
    }
    val now = now()
    val car = service.deck.car.shown(CarGroup.DRIVE, CarGroup.OUTSIDE)
    val message by service.message.collectAsStateWithLifecycle()
    val left = state.config.driverSide == DriverSide.LEFT
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), spacedBy(16.dp), Alignment.CenterVertically) {
        val shown = state.config.showRail
        val rail = @Composable {
            IconButton(
                DeckIcon.RAIL, stringResource(if (shown) R.string.rail_hide else R.string.rail_show), Modifier.mirrored(state), size = 24,
                fill = Color.Transparent,
            ) { service.controller.send(DeckEvent.Configure { it.copy(showRail = !shown) }) }
        }
        if (left) rail()
        Words(timeText(now, DateFormat.is24HourFormat(service), Locale.getDefault()), size = 21, bold = true, maxLines = 1)
        val words = message
        if (words != null) {
            val line = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
            FittedWords(words, line, maxLines = 2, bold = true, color = DeckTheme.colors.accent2Text)
        } else {
            Words(dateText(now, "EEE, d MMM", Locale.getDefault()), Modifier.weight(1f), size = 16, bold = true, maxLines = 1)
            car.speedKmh?.let { Words(stringResource(R.string.strip_speed, it), size = 16, bold = true, maxLines = 1) }
            car.outsideTempC?.let { Words(stringResource(R.string.strip_outside, it), size = 16, bold = true, maxLines = 1) }
        }
        Bell(service, state)
        if (words == null) {
            if (status.phone) Glyph(DeckIcon.BLUETOOTH, label = stringResource(R.string.strip_phone), size = 22)
            if (status.wifi) Glyph(DeckIcon.WIFI, label = stringResource(R.string.strip_wifi), size = 22)
        }
        if (!left) rail()
    }
}

/** How long a line of the strip stays: about what it takes to read it with the eyes on the road between two looks. */
internal fun messageMs(text: String) = (text.length * 90L).coerceIn(4_000, 8_000)

/** The notifications' page, and how many are new. It stays while a message takes the rest of the line. */
@Composable
private fun Bell(service: DeckService, state: DeckState) {
    val unread = service.deck.alerts.state.collectAsStateWithLifecycle().value.unread
    val name = stringResource(R.string.card_notifications)
    val label = if (unread == 0) name else "$name: ${pluralStringResource(R.plurals.new_count, unread, unread)}"
    val open = state.page == Page.NOTIFICATIONS
    Box {
        IconButton(DeckIcon.NOTIFICATIONS, label, main = open, size = 24, fill = if (open) DeckTheme.colors.accent else Color.Transparent) {
            service.controller.send(DeckEvent.Toggle(Page.NOTIFICATIONS))
        }
        // On the bell's shoulder: the strip has little space above it.
        if (!open) Unread(unread, Modifier.align(Alignment.TopEnd).offset(2.dp, 6.dp))
    }
}

/** The rail in the icon is on the driver's side too. */
private fun Modifier.mirrored(state: DeckState) = scale(if (state.config.driverSide == DriverSide.LEFT) 1f else -1f, 1f)

private fun statusOf(context: Context): Status {
    val network = context.getSystemService(ConnectivityManager::class.java)
    val wifi = network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    return Status(phoneConnected(context), wifi)
}

/** The car is the headset of the phone, in profiles that Android 11 does not name. Not yet seen on the car. */
@SuppressLint("MissingPermission")
private fun phoneConnected(context: Context): Boolean {
    if (context.checkSelfPermission(Manifest.permission.BLUETOOTH) != PackageManager.PERMISSION_GRANTED) return false
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
    return listOf(HEADSET_CLIENT, A2DP_SINK).any { adapter.getProfileConnectionState(it) == BluetoothAdapter.STATE_CONNECTED }
}

private const val A2DP_SINK = 11
private const val HEADSET_CLIENT = 16

/** Three fixed buttons and the user's five. Also in a sheet, while the rail is hidden: a tap that goes elsewhere closes it first. */
@Composable
fun Rail(service: DeckService, state: DeckState) {
    val controller = service.controller
    val groups = state.config.quick.mapNotNull { it.group }.distinct()
    val car = key(groups) { service.deck.car.shown(*groups.toTypedArray()) }
    val quick = state.config.quick.map { it.button(service, state, car) }
    fun leaving(action: () -> Unit): () -> Unit = {
        if (state.sheet == Sheet.Rail) controller.send(DeckEvent.CloseSheet)
        action()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 13.dp), spacedBy(7.dp)) {
        val button = Modifier.weight(1f).fillMaxWidth()

        @Composable
        fun Fixed(page: Page, icon: DeckIcon, name: Int) {
            val open = state.page == page || page == Page.APPS && state.page == Page.FAVOURITES
            Box(button) {
                val text = stringResource(name)
                RailButton(icon, text, Modifier.fillMaxSize(), open, fixed = true, size = TextSize.LABEL, onClick = leaving {
                    controller.send(DeckEvent.Toggle(if (open) state.page!! else page))
                })
                if (page == Page.SETTINGS && !open) UpdateDot(Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
        }
        Fixed(Page.APPS, DeckIcon.APPS, R.string.rail_apps)
        Fixed(Page.OPEN_APPS, DeckIcon.OPEN_APPS, R.string.rail_open)
        quick.forEach {
            Box(button) {
                RailButton(
                    it.icon, it.text, Modifier.fillMaxSize(), it.on, picture = it.picture, size = TextSize.LABEL,
                    onClick = if (it.stays) it.onClick else leaving(it.onClick),
                )
                // On the open page the button has the mark's own colour.
                if (!it.on) Unread(it.unread, Modifier.align(Alignment.TopEnd).padding(6.dp))
                it.news?.let { text ->
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp).background(DeckTheme.colors.accent, CircleShape)
                            .semantics { contentDescription = text },
                    )
                }
            }
        }
        Fixed(Page.SETTINGS, DeckIcon.SETTINGS, R.string.rail_settings)
    }
}

/**
 * From the driver's end: the button that opens the rail while that is hidden, the layout, the temperature, the fan and the volume. A tap
 * on the temperature offers to switch the climate on or off, one on the speaker mutes.
 */
@Composable
fun Dock(service: DeckService, state: DeckState) = OnWallpaper {
    val repo = service.deck.car
    val car = repo.shown(CarGroup.CLIMATE)
    val controller = service.controller
    val wide = state.grid == Grid.LANDSCAPE
    val opener = !state.config.showRail
    DeckBar(Modifier.fillMaxSize().padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 14.dp)) {
        // The prototype's widths are of a 16:9 screen: a 4:3 one shares what it has in the same proportion.
        val step = if (wide) Modifier.weight(288f).padding(horizontal = 6.dp) else Modifier
        val rail = @Composable {
            IconButton(
                DeckIcon.RAIL, stringResource(R.string.rail_open_now), Modifier.mirrored(state).width(64.dp).height(72.dp),
                state.sheet == Sheet.Rail,
            ) {
                controller.send(DeckEvent.ToggleSheet(Sheet.Rail))
            }
        }
        val name = state.centre?.let { appName(it) } ?: state.zoom?.let(state.config::appCard)?.title()
            ?: state.config.currentLayout.title()
        val chosen = if (state.centre == null) state.config.selected else -1
        val pager = if (wide) Modifier.weight(380f).padding(horizontal = 6.dp) else if (opener) Modifier.width(210.dp) else Modifier
        val layouts = @Composable {
            Pager(name, state.config.active.size, chosen, pager, { controller.send(DeckEvent.Home) }) {
                controller.send(DeckEvent.Turn(it))
            }
        }
        val temperature = car.cabinTempC
        val climate = @Composable {
            Stepper(
                temperature?.let(::degrees), stringResource(R.string.label_temperature), step,
                canLess = (temperature ?: 0) > TEMP_RANGE.first, canMore = (temperature ?: 0) < TEMP_RANGE.last,
                action = stringResource(R.string.climate_switch),
                onValue = { controller.send(DeckEvent.ToggleSheet(Sheet.Choice(BuiltinAction.AC))) },
                onLess = { service.tell { repo.stepTemp(-1) } }, onMore = { service.tell { repo.stepTemp(1) } },
            )
        }
        val fan = car.fanLevel
        val air = @Composable {
            Stepper(
                fan?.toString(), stringResource(R.string.label_fan), step, DeckIcon.FAN,
                canLess = (fan ?: 0) > FAN_RANGE.first, canMore = (fan ?: 0) < FAN_RANGE.last,
                onLess = { service.tell { repo.stepFan(-1) } }, onMore = { service.tell { repo.stepFan(1) } },
            )
        }
        val sound = @Composable { Volume(service, if (wide) Modifier.weight(232f).padding(horizontal = 6.dp) else Modifier) }
        val parts = listOfNotNull(rail.takeIf { opener }, layouts, climate, air, sound)
        (if (state.config.driverSide == DriverSide.LEFT) parts else parts.reversed()).forEach { it() }
    }
}

/**
 * As the wheel's buttons: a stream's own volume is fixed on Android Automotive. The car moves what is playing, and shows its own bar.
 * The icon is what Android says of the music stream, also when something else muted it, while a tap mutes the stream that is active.
 */
@Composable
private fun Volume(context: Context, modifier: Modifier) {
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var muted by remember { mutableStateOf(false) }
    suspend fun look() {
        muted = withContext(Dispatchers.IO) { audio.isStreamMute(AudioManager.STREAM_MUSIC) }
    }
    LaunchedEffect(audio) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                look()
                delay(2_000)
            }
        }
    }
    fun adjust(how: Int) {
        audio.adjustVolume(how, 0)
        scope.launch {
            // The car's own audio service has the last word, a moment later.
            delay(200)
            look()
        }
    }
    Stepper(
        "", stringResource(R.string.label_volume), modifier, if (muted) DeckIcon.MUTE else DeckIcon.VOLUME,
        action = stringResource(if (muted) R.string.volume_unmute else R.string.volume_mute),
        onValue = { adjust(AudioManager.ADJUST_TOGGLE_MUTE) },
        onLess = { adjust(AudioManager.ADJUST_LOWER) }, onMore = { adjust(AudioManager.ADJUST_RAISE) },
    )
}

@Composable
fun Layout.title() = name ?: Preset.of(id)?.let { stringResource(it.label) } ?: id

@get:StringRes
val Preset.label
    get() = when (this) {
        Preset.DUO -> R.string.preset_duo
        Preset.MINI -> R.string.preset_mini
        Preset.NAVEGAR -> R.string.preset_navegar
        Preset.COLUNA -> R.string.preset_coluna
        Preset.PAINEL -> R.string.preset_painel
        Preset.CINEMA -> R.string.preset_cinema
    }
