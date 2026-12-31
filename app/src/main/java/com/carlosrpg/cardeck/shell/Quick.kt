package com.carlosrpg.cardeck.shell

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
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
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.OpenApp
import com.carlosrpg.cardeck.model.QuickAction
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space

/** A button of the user's part of the rail as it is now. [stays]: it changes something in place, so a rail opened for a moment stays. */
class QuickButton(
    val icon: DeckIcon, val text: String, val on: Boolean = false, val picture: ImageBitmap? = null, val stays: Boolean = false,
    val unread: Int = 0, val onClick: () -> Unit,
)

/** What the button of this action shows of the car. */
val QuickAction.group
    get() = when (this) {
        BuiltinAction.DRIVE_MODE, BuiltinAction.BATTERY_MODE, BuiltinAction.REGEN -> CarGroup.MODES
        BuiltinAction.AUTO_HOLD -> CarGroup.ASSIST
        BuiltinAction.RECIRCULATION, BuiltinAction.AC -> CarGroup.CLIMATE
        else -> null
    }

/** [car] has the [group] of this action. */
@Composable
fun QuickAction.button(service: DeckService, state: DeckState, car: CarState): QuickButton {
    val send = service.controller::send
    val repo = service.deck.car
    @Composable
    fun toggle(icon: DeckIcon, text: Int, value: Boolean?, set: suspend (Boolean) -> Verdict) =
        QuickButton(icon, stringResource(text), on = value == true, stays = true) { service.tell { set(value != true) } }

    @Composable
    fun choice(action: BuiltinAction, icon: DeckIcon, value: Int?, format: Int, name: Int) = QuickButton(
        icon, value?.let { stringResource(format, stringResource(it).lowercase()) } ?: stringResource(name),
        on = state.sheet == Sheet.Choice(action),
    ) { send(DeckEvent.ToggleSheet(Sheet.Choice(action))) }

    fun page(page: Page, icon: DeckIcon, text: String, unread: Int = 0) =
        QuickButton(icon, text, state.page == page, unread = unread) { send(DeckEvent.Toggle(page)) }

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
        BuiltinAction.DRIVE_MODE ->
            choice(BuiltinAction.DRIVE_MODE, DeckIcon.DRIVE_MODE, car.driveMode?.label, R.string.quick_drive_now, R.string.quick_drive)
        BuiltinAction.BATTERY_MODE -> choice(
            BuiltinAction.BATTERY_MODE, DeckIcon.BATTERY_MODE, car.batteryMode?.label, R.string.quick_battery_now, R.string.quick_battery,
        )
        BuiltinAction.REGEN -> choice(BuiltinAction.REGEN, DeckIcon.REGEN, car.regen?.label, R.string.quick_regen_now, R.string.quick_regen)
        BuiltinAction.AUTO_HOLD ->
            toggle(DeckIcon.AUTO_HOLD, R.string.car_auto_hold, car.autoHold) { repo.setAssist(Assist.AUTO_HOLD, it) }
        BuiltinAction.RECIRCULATION -> toggle(DeckIcon.RECIRCULATION, R.string.quick_recirculation, car.recirculation) {
            repo.setClimate(ClimateSwitch.RECIRCULATION, it)
        }
        BuiltinAction.AC -> toggle(DeckIcon.AC, R.string.car_ac, car.acOn) { repo.setClimate(ClimateSwitch.AC, it) }
        is OpenApp -> service.deck.apps.installed.collectAsStateWithLifecycle().value.find { it.packageName == packageName }.let { app ->
            QuickButton(DeckIcon.APPS, app?.name ?: packageName.substringAfterLast('.'), state.centre == packageName, app?.icon) {
                service.openApp(packageName)
            }
        }
        BuiltinAction.CLUSTER -> page(Page.CLUSTER, DeckIcon.CLUSTER, stringResource(R.string.quick_cluster))
        BuiltinAction.MESSAGES -> page(
            Page.MESSAGES, DeckIcon.MESSAGE, stringResource(R.string.card_messages),
            service.deck.messages.state.collectAsStateWithLifecycle().value.unread,
        )
        BuiltinAction.NOTIFICATIONS -> page(
            Page.NOTIFICATIONS, DeckIcon.NOTIFICATIONS, stringResource(R.string.card_notifications),
            service.deck.alerts.state.collectAsStateWithLifecycle().value.unread,
        )
        BuiltinAction.VOICE -> QuickButton(DeckIcon.VOICE, stringResource(R.string.quick_voice), state.sheet == Sheet.Voice) {
            send(DeckEvent.ToggleSheet(Sheet.Voice))
        }
    }
}

/** Not yet seen on the car. */
private fun connectPhone(which: String) = Intent("com.desaysv.setting.ACTION_LINK_DEVICE_SETTING_$which")
    .setClassName("com.desaysv.setting", "com.desaysv.setting.ui.activity.SettingActivity")

/**
 * The values of a mode side by side, not a button that cycles: the car answers a change of the drive mode with a full-screen picker of
 * its own, which would be over the button at the second tap.
 */
@Composable
internal fun Choice(service: DeckService, action: BuiltinAction, modifier: Modifier) {
    val repo = service.deck.car
    val car = repo.shown(CarGroup.MODES)
    val (title, options) = when (action) {
        BuiltinAction.DRIVE_MODE -> R.string.car_drive_mode to
            DriveMode.entries.map { Option(it.label, it == car.driveMode) { repo.setDriveMode(it) } }
        BuiltinAction.BATTERY_MODE -> R.string.car_battery_mode to
            BatteryMode.entries.map { Option(it.label, it == car.batteryMode) { repo.setBatteryMode(it) } }
        else -> R.string.car_regen to RegenLevel.entries.map { Option(it.label, it == car.regen) { repo.setRegen(it) } }
    }
    val close = { service.controller.send(DeckEvent.CloseSheet); Unit }
    SheetFrame(stringResource(title), modifier.pointerInput(Unit) { detectTapGestures { } }, close) {
        Row(horizontalArrangement = spacedBy(Space.gap)) {
            options.forEach { option ->
                BigButton(stringResource(option.label), Modifier.weight(1f).heightIn(min = 96.dp), main = option.on, size = 22) {
                    service.tell(option.set)
                    close()
                }
            }
        }
    }
}

private class Option(val label: Int, val on: Boolean, val set: suspend () -> Verdict)
