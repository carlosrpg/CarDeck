package com.carlosrpg.cardeck.shell

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.ClimateSwitch
import app.jconfig.carbus.carinfo.RegenLevel
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.Assist
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.DriveMode
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.label
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.cards.Answering
import com.carlosrpg.cardeck.cards.climateReads
import com.carlosrpg.cardeck.cards.rememberAnswers
import com.carlosrpg.cardeck.cluster.ClusterState
import com.carlosrpg.cardeck.cluster.Problem
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.OpenApp
import com.carlosrpg.cardeck.model.QuickAction
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space

/**
 * A button of the user's part of the rail as it is now. [stays]: it changes something in place, so a rail opened for a moment stays.
 * [news]: what the dot on it says; null: no dot.
 */
class QuickButton(
    val icon: DeckIcon, val text: String, val on: Boolean = false, val picture: ImageBitmap? = null, val stays: Boolean = false,
    val unread: Int = 0, val news: String? = null, val onClick: () -> Unit,
)

/** What the button of this action shows of the car. */
val QuickAction.group
    get() = when (this) {
        BuiltinAction.DRIVE_MODE, BuiltinAction.BATTERY_MODE, BuiltinAction.REGEN -> CarGroup.MODES
        BuiltinAction.AUTO_HOLD -> CarGroup.ASSIST
        BuiltinAction.RECIRCULATION, BuiltinAction.AC -> CarGroup.CLIMATE
        else -> null
    }

/** Without the value of the car, for the choice of the rail's buttons. */
@get:StringRes
val BuiltinAction.label
    get() = when (this) {
        BuiltinAction.CLUSTER -> R.string.quick_cluster
        BuiltinAction.FILES -> R.string.quick_files
        BuiltinAction.ANDROID_AUTO -> R.string.quick_android_auto
        BuiltinAction.CARPLAY -> R.string.quick_carplay
        BuiltinAction.MESSAGES -> R.string.card_messages
        BuiltinAction.DRIVE_MODE -> R.string.quick_drive
        BuiltinAction.BATTERY_MODE -> R.string.quick_battery
        BuiltinAction.REGEN -> R.string.quick_regen
        BuiltinAction.AUTO_HOLD -> R.string.car_auto_hold
        BuiltinAction.RECIRCULATION -> R.string.quick_recirculation
        BuiltinAction.AC -> R.string.car_ac
        BuiltinAction.VOICE -> R.string.quick_voice
        BuiltinAction.NOTIFICATIONS -> R.string.card_notifications
        BuiltinAction.TRIPS -> R.string.trips_title
        BuiltinAction.HOME -> R.string.rail_home
        BuiltinAction.BACK -> R.string.rail_back
    }

val BuiltinAction.icon
    get() = when (this) {
        BuiltinAction.CLUSTER -> DeckIcon.CLUSTER
        BuiltinAction.FILES -> DeckIcon.FILES
        BuiltinAction.ANDROID_AUTO -> DeckIcon.ANDROID_AUTO
        BuiltinAction.CARPLAY -> DeckIcon.CARPLAY
        BuiltinAction.MESSAGES -> DeckIcon.MESSAGE
        BuiltinAction.DRIVE_MODE -> DeckIcon.DRIVE_MODE
        BuiltinAction.BATTERY_MODE -> DeckIcon.BATTERY_MODE
        BuiltinAction.REGEN -> DeckIcon.REGEN
        BuiltinAction.AUTO_HOLD -> DeckIcon.AUTO_HOLD
        BuiltinAction.RECIRCULATION -> DeckIcon.RECIRCULATION
        BuiltinAction.AC -> DeckIcon.AC
        BuiltinAction.VOICE -> DeckIcon.VOICE
        BuiltinAction.NOTIFICATIONS -> DeckIcon.NOTIFICATIONS
        BuiltinAction.TRIPS -> DeckIcon.TRIP
        BuiltinAction.HOME -> DeckIcon.HOME
        BuiltinAction.BACK -> DeckIcon.BACK
    }

/** [car] has the [group] of this action. */
@Composable
fun QuickAction.button(service: DeckService, state: DeckState, car: CarState): QuickButton {
    val send = service.controller::send
    val repo = service.deck.car
    @Composable
    fun BuiltinAction.toggle(value: Boolean?, set: suspend (Boolean) -> Verdict) =
        QuickButton(icon, stringResource(label), on = value == true, stays = true) { service.tell { set(value != true) } }

    @Composable
    fun BuiltinAction.choice(value: Int?, format: Int) = QuickButton(
        icon, value?.let { stringResource(format, stringResource(it).lowercase()) } ?: stringResource(label),
        on = state.sheet == Sheet.Choice(this),
    ) { send(DeckEvent.ToggleSheet(Sheet.Choice(this))) }

    @Composable
    fun BuiltinAction.page(page: Page, unread: Int = 0, news: String? = null) =
        QuickButton(icon, stringResource(label), state.page == page, unread = unread, news = news) { send(DeckEvent.Toggle(page)) }

    return when (this) {
        BuiltinAction.FILES -> {
            val none = stringResource(R.string.no_file_manager)
            // Looked for at the tap: the list of the apps may still be on its way when this is drawn.
            QuickButton(DeckIcon.FILES, stringResource(R.string.quick_files)) {
                service.deck.apps.fileManager()?.let(service::openApp) ?: service.say(none)
            }
        }
        // As the car's own launcher: with no phone connected it opens the page of the car's settings to connect one. A projection is not
        // in the list of apps, so its button names it.
        BuiltinAction.ANDROID_AUTO -> stringResource(R.string.quick_android_auto).let {
            QuickButton(DeckIcon.ANDROID_AUTO, it) { service.openFullScreen("com.google.android.projection.sink", connectPhone("AA"), it) }
        }
        BuiltinAction.CARPLAY -> stringResource(R.string.quick_carplay).let {
            QuickButton(DeckIcon.CARPLAY, it) { service.openFullScreen("com.desaysv.vehicle.carplayapp", connectPhone("CP"), it) }
        }
        BuiltinAction.DRIVE_MODE -> BuiltinAction.DRIVE_MODE.choice(car.driveMode?.label, R.string.quick_drive_now)
        BuiltinAction.BATTERY_MODE -> BuiltinAction.BATTERY_MODE.choice(car.batteryMode?.label, R.string.quick_battery_now)
        BuiltinAction.REGEN -> BuiltinAction.REGEN.choice(car.regen?.label, R.string.quick_regen_now)
        BuiltinAction.AUTO_HOLD -> BuiltinAction.AUTO_HOLD.toggle(car.autoHold) { repo.setAssist(Assist.AUTO_HOLD, it) }
        BuiltinAction.RECIRCULATION -> BuiltinAction.RECIRCULATION.toggle(car.recirculation) {
            repo.setClimate(ClimateSwitch.RECIRCULATION, it)
        }
        BuiltinAction.AC -> BuiltinAction.AC.toggle(car.acOn) { repo.setClimate(ClimateSwitch.AC, it) }
        is OpenApp -> service.deck.apps.installed.collectAsStateWithLifecycle().value.find { it.packageName == packageName }.let { app ->
            QuickButton(DeckIcon.APPS, app?.name ?: packageName.substringAfterLast('.'), state.centre == packageName, app?.icon) {
                service.openApp(packageName)
            }
        }
        BuiltinAction.CLUSTER -> {
            val lost = service.clusterLost.collectAsStateWithLifecycle().value
            BuiltinAction.CLUSTER.page(Page.CLUSTER, news = if (lost) stringResource(R.string.cluster_lost_some) else null)
        }
        BuiltinAction.TRIPS -> BuiltinAction.TRIPS.page(Page.TRIPS)
        BuiltinAction.HOME -> {
            val home = state.page == null && state.centre == null && state.zoom == null
            QuickButton(DeckIcon.HOME, stringResource(R.string.rail_home), home) { send(DeckEvent.Home) }
        }
        BuiltinAction.BACK -> QuickButton(DeckIcon.BACK, stringResource(R.string.rail_back)) { service.goBack() }
        BuiltinAction.MESSAGES -> {
            BuiltinAction.MESSAGES.page(Page.MESSAGES, service.deck.messages.state.collectAsStateWithLifecycle().value.unread)
        }
        BuiltinAction.NOTIFICATIONS -> {
            BuiltinAction.NOTIFICATIONS.page(Page.NOTIFICATIONS, service.deck.alerts.state.collectAsStateWithLifecycle().value.unread)
        }
        BuiltinAction.VOICE -> QuickButton(DeckIcon.VOICE, stringResource(R.string.quick_voice), state.sheet == Sheet.Voice) {
            send(DeckEvent.ToggleSheet(Sheet.Voice))
        }
    }
}

/** The deck gave way on the cluster to another app. It only says so: the way back is on the cluster's page. */
internal val ClusterState.isLost get() = problem == Problem.TAKEN || problem == Problem.COVERED

/** Not yet seen on the car. */
private fun connectPhone(which: String) = Intent("com.desaysv.setting.ACTION_LINK_DEVICE_SETTING_$which")
    .setClassName("com.desaysv.setting", "com.desaysv.setting.ui.activity.SettingActivity")

/**
 * The values of a mode side by side, not a button that cycles: the car answers a change of the drive mode with a full-screen picker of
 * its own, which would be over the button at the second tap. It closes when the car takes the order; why it does not is said in it.
 *
 * [BuiltinAction.AC] is the whole climate system, from the dock's temperature: it stays open, for the title to say what the car answers.
 */
@Composable
internal fun Choice(service: DeckService, action: BuiltinAction, modifier: Modifier) {
    val repo = service.deck.car
    val climate = action == BuiltinAction.AC
    val car = repo.shown(if (climate) CarGroup.CLIMATE else CarGroup.MODES)
    val raw by repo.raw.collectAsStateWithLifecycle()
    val answers = rememberAnswers()
    val (title, options) = when (action) {
        BuiltinAction.AC -> when (climateReads(car, raw)) {
            true -> R.string.climate_is_on
            false -> R.string.climate_is_off
            null -> R.string.climate_unknown
        } to listOf(true, false).map {
            Option(if (it) R.string.climate_turn_on else R.string.climate_turn_off, false) { repo.setClimate(ClimateSwitch.POWER, it) }
        }
        BuiltinAction.DRIVE_MODE -> R.string.car_drive_mode to
            DriveMode.entries.map { Option(it.label, it == car.driveMode) { repo.setDriveMode(it) } }
        BuiltinAction.BATTERY_MODE -> R.string.car_battery_mode to
            BatteryMode.entries.map { Option(it.label, it == car.batteryMode) { repo.setBatteryMode(it) } }
        else -> R.string.car_regen to RegenLevel.entries.map { Option(it.label, it == car.regen) { repo.setRegen(it) } }
    }
    val close = { service.controller.send(DeckEvent.CloseSheet); Unit }
    SheetFrame(stringResource(title), modifier.pointerInput(Unit) { detectTapGestures { } }, close) {
        Answering(answers, R.string.car_climate, modifier = Modifier.fillMaxWidth().height(96.dp)) { place ->
            Row(place, spacedBy(Space.gap)) {
                options.forEach { option ->
                    BigButton(stringResource(option.label), Modifier.weight(1f).fillMaxHeight(), main = option.on, size = 22) {
                        // One place for the answer, whatever the sheet is of.
                        answers.tell(R.string.car_climate) {
                            option.set().also { if (it is Verdict.Allowed && !climate) close() }
                        }
                    }
                }
            }
        }
    }
}

private class Option(val label: Int, val on: Boolean, val set: suspend () -> Verdict)
