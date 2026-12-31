package com.carlosrpg.cardeck.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.LayoutPicture
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.label
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.CheckRow
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.Words

internal enum class WelcomeStep(val title: Int, val text: Int) {
    LOOK(R.string.welcome_title, R.string.welcome_look), LAYOUT(R.string.welcome_layout_title, R.string.welcome_layout),
    PERMISSIONS(R.string.settings_permissions, R.string.welcome_permissions), VIDEO(R.string.video_title, R.string.video_text);

    companion object {
        /** By the page's [detail]; null: the first. */
        fun of(detail: String?) = entries.find { it.name == detail } ?: LOOK
    }
}

/**
 * The first run, one thing at a time; each choice is made at once, behind the page too. Skipping keeps the standard ones; closing it only
 * puts it off until the next start.
 */
@Composable
internal fun WelcomePage(state: DeckState, send: (DeckEvent) -> Unit) {
    val config = state.config
    val set = SetConfig { change -> send(DeckEvent.Configure { it.change() }) }
    val step = WelcomeStep.of(state.detail)
    fun finish() {
        set { copy(welcomed = true) }
        send(DeckEvent.Home)
    }
    val last = step == WelcomeStep.entries.last()
    SheetFrame(stringResource(step.title), Modifier.fillMaxSize(), { send(DeckEvent.Home) }, action = {
        if (!last) BigButton(stringResource(R.string.welcome_skip)) { finish() }
    }) {
        Words(stringResource(step.text), size = 20)
        Box(Modifier.weight(1f)) {
            key(step) {
                Scrolled {
                    when (step) {
                        WelcomeStep.LOOK -> Looks(config, set)
                        WelcomeStep.LAYOUT -> {
                            val picture = if (state.grid == Grid.PORTRAIT) DpSize(150.dp, 196.dp) else DpSize(180.dp, 122.dp)
                            Preset.entries.chunked(3).forEach { row ->
                                Row(horizontalArrangement = spacedBy(Space.gap)) {
                                    row.forEach { preset ->
                                        Tile(
                                            stringResource(preset.label), Modifier.weight(1f), config.active[config.selected] == preset.id,
                                            onClick = { set { assign(selected, preset.id) } },
                                        ) {
                                            LayoutPicture(config.cards(preset.layout, state.grid), state.grid, Modifier.size(picture))
                                        }
                                    }
                                }
                            }
                            DriversSide(config, set)
                        }
                        WelcomeStep.PERMISSIONS -> PermissionList()
                        WelcomeStep.VIDEO -> {
                            CheckRow(stringResource(R.string.video_check), !config.videoWarning) { set { copy(videoWarning = !it) } }
                            How(stringResource(R.string.welcome_later))
                        }
                    }
                }
            }
        }
        Row(Modifier.height(72.dp), spacedBy(Space.gap), Alignment.CenterVertically) {
            val button = Modifier.widthIn(min = 180.dp).fillMaxHeight()
            val parts = listOf<@Composable () -> Unit>(
                {
                    BigButton(stringResource(if (last) R.string.welcome_start else R.string.welcome_next), button, main = true) {
                        if (last) finish() else send(DeckEvent.Open(Page.WELCOME, WelcomeStep.entries[step.ordinal + 1].name))
                    }
                },
                { BigButton(stringResource(R.string.rail_back), button, enabled = step.ordinal > 0) { send(DeckEvent.Back) } },
                { Spacer(Modifier.weight(1f)) },
                {
                    WelcomeStep.entries.forEach {
                        val colors = DeckTheme.colors
                        val on = it == step
                        val fill = if (on) colors.accent else colors.track
                        Spacer(Modifier.size(if (on) 28.dp else 12.dp, 12.dp).background(fill, CircleShape))
                    }
                },
            )
            (if (config.driverSide == DriverSide.LEFT) parts else parts.asReversed()).forEach { it() }
        }
    }
}
