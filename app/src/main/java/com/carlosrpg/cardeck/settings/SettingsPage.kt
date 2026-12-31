package com.carlosrpg.cardeck.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.model.ThemeMode
import com.carlosrpg.cardeck.shell.Commands
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.Permissions
import com.carlosrpg.cardeck.shell.lab.LabActivity
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.theme.isDark
import com.carlosrpg.cardeck.theme.palette
import kotlinx.coroutines.delay

/** What can be set for now; the layouts, the rail's buttons and the video apps come with the full settings and the editor. */
@Composable
fun SettingsPage(config: DeckConfig, service: DeckService) {
    fun set(change: DeckConfig.() -> DeckConfig) {
        service.controller.send(DeckEvent.Configure { it.change() })
    }
    SheetFrame(stringResource(R.string.rail_settings), Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), spacedBy(Space.gap)) {
            val lacking = rememberLacking()
            if (lacking.isNotEmpty()) {
                Title(R.string.settings_permissions)
                Words(stringResource(R.string.settings_permissions_how))
                lacking.forEach { Commands(it) }
            }
            Title(R.string.settings_theme)
            Segments(listOf(R.string.mode_dark, R.string.mode_light, R.string.mode_auto).map { stringResource(it) }, config.mode.ordinal) {
                set { copy(mode = ThemeMode.entries[it]) }
            }
            Skin.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = spacedBy(Space.gap)) {
                    row.forEach { skin ->
                        val choose = { set { copy(skin = skin) } }
                        Tile(stringResource(skin.label), Modifier.weight(1f), skin == config.skin, onClick = choose) {
                            Swatch(skin, config.mode.isDark())
                        }
                    }
                }
            }
            Title(R.string.settings_screen)
            ToggleRow(stringResource(R.string.settings_rail), config.showRail, filled = true) { set { copy(showRail = it) } }
            ToggleRow(stringResource(R.string.settings_cover), config.coverBars, filled = true) { set { copy(coverBars = it) } }
            Words(stringResource(R.string.settings_driver), bold = true)
            Segments(listOf(R.string.driver_left, R.string.driver_right).map { stringResource(it) }, config.driverSide.ordinal) {
                set { copy(driverSide = DriverSide.entries[it]) }
            }
            Title(R.string.settings_car)
            ToggleRow(stringResource(R.string.settings_start), config.startWithCar, filled = true) { set { copy(startWithCar = it) } }
            ToggleRow(stringResource(R.string.settings_home), config.answerHome, filled = true) { set { copy(answerHome = it) } }
            ToggleRow(stringResource(R.string.settings_video), config.videoWarning, filled = true) { set { copy(videoWarning = it) } }
            Row(Modifier.padding(top = 10.dp), spacedBy(Space.gap)) {
                BigButton(stringResource(R.string.lab_title), Modifier.weight(1f).height(72.dp)) {
                    service.startActivity(Intent(service, LabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                BigButton(stringResource(R.string.leave), Modifier.weight(1f).height(72.dp)) { service.leave() }
            }
        }
    }
}

/** Looked at while the page is open: they are given from a computer. */
@Composable
private fun rememberLacking(): List<Permissions> {
    val context = LocalContext.current
    return produceState(remember { Permissions.lacking(context) }) {
        while (true) {
            delay(1_000)
            value = Permissions.lacking(context)
        }
    }.value
}

@Composable
private fun Title(text: Int) =
    Words(stringResource(text), Modifier.padding(top = 10.dp), size = 22, bold = true, color = DeckTheme.colors.muted)

/** A skin's background with a card and its two accents. */
@Composable
private fun Swatch(skin: Skin, dark: Boolean) {
    val colors = palette(skin, dark).base
    val shape = DeckTheme.style.tile
    Row(Modifier.fillMaxWidth().height(96.dp).background(colors.background, shape).padding(10.dp), spacedBy(6.dp)) {
        Spacer(Modifier.weight(2f).fillMaxHeight().background(colors.solid, shape))
        Column(Modifier.weight(1f), spacedBy(6.dp)) {
            Spacer(Modifier.weight(1f).fillMaxWidth().background(colors.accent, shape))
            Spacer(Modifier.weight(1f).fillMaxWidth().background(colors.accent2, shape))
        }
    }
}

private val Skin.label
    get() = when (this) {
        Skin.AURORA -> R.string.skin_aurora
        Skin.CHRONO -> R.string.skin_chrono
        Skin.HORIZON -> R.string.skin_horizon
        Skin.TRAIL -> R.string.skin_trail
        Skin.MATRIX -> R.string.skin_matrix
        Skin.BLOCKS -> R.string.skin_blocks
    }
