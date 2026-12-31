package com.carlosrpg.cardeck.voice

import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.shell.DeckApp
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.label
import com.carlosrpg.cardeck.shell.openApp

/** Does what the driver [said], exactly as the button for it would, and answers in words. Nothing goes to the car. */
fun DeckApp.obey(said: String): String {
    val config = controller.state.value?.config
    val layouts = config?.active.orEmpty().map { id -> config?.layout(id)?.name ?: Preset.of(id)?.let { getString(it.label) } ?: id }
    val command = command(said, apps.installed.value.map { it.name to it.packageName }, layouts) ?: return getString(R.string.talk_help)
    if (command is Command.Open) {
        DeckService.running.value?.openApp(command.app)
        return getString(R.string.talk_opening, apps.find(command.app)?.name ?: command.app)
    }
    if (command == Command.Back) {
        // The voice's own sheet is not what the driver means.
        controller.send(DeckEvent.CloseSheet)
        DeckService.running.value?.goBack()
        return getString(R.string.talk_done)
    }
    controller.send(
        when (command) {
            is Command.Show -> DeckEvent.ShowLayout(command.slot)
            // Only the layouts, around: a voice does not see where they end.
            is Command.Turn -> DeckEvent.ShowLayout(config?.run { (selected + command.by).mod(active.size) } ?: 0)
            is Command.Go -> DeckEvent.Open(command.page, null)
            else -> DeckEvent.Home
        },
    )
    return getString(R.string.talk_done)
}
