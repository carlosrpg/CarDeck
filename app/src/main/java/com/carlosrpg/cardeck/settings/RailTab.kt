package com.carlosrpg.cardeck.settings

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.apps.InstalledApp
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.OpenApp
import com.carlosrpg.cardeck.model.QuickAction
import com.carlosrpg.cardeck.shell.AppTile
import com.carlosrpg.cardeck.shell.Badged
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.icon
import com.carlosrpg.cardeck.shell.label
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.ListRow
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Tile
import com.carlosrpg.cardeck.theme.ToggleRow
import com.carlosrpg.cardeck.theme.Words
import kotlinx.coroutines.flow.StateFlow

/** The five places of the rail; below, everything that can be in one, which a tap puts in the chosen place. */
@Composable
internal fun RailTab(
    config: DeckConfig, installed: StateFlow<List<InstalledApp>>, covered: Dp, send: (DeckEvent) -> Unit, set: SetConfig,
) {
    val apps by installed.collectAsStateWithLifecycle()
    var place by rememberSaveable { mutableIntStateOf(0) }
    fun put(action: QuickAction) = set { chooseQuick(place, action) }
    AppGrid(apps, covered, {
        ToggleRow(stringResource(R.string.settings_rail), config.showRail, filled = true) { set { copy(showRail = it) } }
        ListRow(
            stringResource(R.string.card_favourites), detail = stringResource(R.string.rail_favourites_how),
            leading = { Glyph(DeckIcon.STAR) }, trailing = { Glyph(DeckIcon.CHEVRON_RIGHT) },
        ) { send(DeckEvent.Open(Page.FAVOURITES, SettingsTab.RAIL.name)) }
        DriversSide(config, set)
        Title(R.string.rail_places)
        How(stringResource(R.string.rail_places_how))
        Row(horizontalArrangement = spacedBy(8.dp)) {
            config.quick.forEachIndexed { i, action ->
                val button = Modifier.weight(1f).height(96.dp)
                when (action) {
                    is BuiltinAction -> RailButton(action.icon, stringResource(action.label), button, on = i == place) { place = i }
                    is OpenApp -> {
                        val app = apps.find { it.packageName == action.packageName }
                        val name = app?.name ?: action.packageName.substringAfterLast('.')
                        RailButton(DeckIcon.APPS, name, button, on = i == place, picture = app?.icon) { place = i }
                    }
                }
            }
        }
        Title(R.string.rail_actions)
        BuiltinAction.entries.chunked(4).forEach { row ->
            Row(horizontalArrangement = spacedBy(Space.gap)) {
                row.forEach { action ->
                    Tile(
                        stringResource(action.label), Modifier.weight(1f).height(108.dp), config.quick[place] == action,
                        onClick = { put(action) },
                    ) {
                        val at = config.quick.indexOf(action)
                        val badge = @Composable { Words("${at + 1}", bold = true) }
                        Badged(badge.takeIf { at >= 0 }, 24.dp) { Glyph(action.icon, size = 34) }
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        Title(R.string.rail_apps_too)
    }) { app ->
        val at = config.quick.indexOf(OpenApp(app.packageName))
        val badge = @Composable { Words("${at + 1}", bold = true) }
        AppTile(app, Modifier.fillMaxWidth().height(APP), at == place, badge.takeIf { at >= 0 }) { put(OpenApp(app.packageName)) }
    }
}
