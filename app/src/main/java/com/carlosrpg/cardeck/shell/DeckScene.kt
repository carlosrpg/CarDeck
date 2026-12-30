package com.carlosrpg.cardeck.shell

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.shell.lab.LabActivity
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckBar
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.Pager
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.window.AppReport
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.Outcome

/** The active layout with its real apps; the other cards, the rail and the dock are placeholders until their own packages exist. */
class DeckScene(private val service: DeckService, private val config: DeckConfig) {
    fun scene(): Scene {
        val grid = service.frame.grid
        val (apps, rest) = config.placement(grid) { service.engine.resolve(it) != null }
        return Scene(
            grid, apps, rest, strip = { Strip() }, rail = { Rail() }, dock = { Dock() }, pane = { Placeholder(it) }, missing = { Missing(it) },
            again = ::scene,
        )
    }

    @Composable
    private fun Strip() = OnWallpaper {
        Row(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(stringResource(R.string.app_name), bold = true)
        }
    }

    @Composable
    private fun Rail() = OnWallpaper {
        Column(Modifier.fillMaxSize().padding(horizontal = 13.dp), verticalArrangement = spacedBy(7.dp)) {
            val button = Modifier.weight(1f).fillMaxWidth()
            RailButton(DeckIcon.HOME, stringResource(R.string.rail_home), button, on = true, fixed = true) { service.open(config) }
            RailButton(DeckIcon.BACK, stringResource(R.string.rail_back), button, fixed = true) {
                DeckAccessibilityService.running.value?.back()
            }
            RailButton(DeckIcon.SETTINGS, stringResource(R.string.lab_title_short), button, fixed = true) {
                service.startActivity(Intent(service, LabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            RailButton(DeckIcon.CLOSE, stringResource(R.string.leave), button, fixed = true) { service.leave() }
            // The prototype's ten places; the others come with the real rail.
            Spacer(Modifier.weight(6f))
        }
    }

    @Composable
    private fun Dock() = OnWallpaper {
        DeckBar(Modifier.fillMaxSize().padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 14.dp)) {
            Pager(config.currentLayout.run { name ?: id }, config.active.size, config.selected) { service.open(config.turn(it)) }
        }
    }

    @Composable
    private fun Placeholder(key: String) = DeckCard(Modifier.fillMaxSize(), BuiltinCard.entries.find { it.key == key }, title = key) {}

    @Composable
    private fun Missing(report: AppReport) = DeckCard(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize(), spacedBy(Space.gap, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Words(stringResource(if (report.outcome == Outcome.ON_CLUSTER) R.string.app_on_cluster else R.string.app_not_here, report.app))
            BigButton(stringResource(R.string.open_in_centre), main = true) { service.openInCentre(report.app) }
        }
    }
}

/**
 * The cells of the active layout on [grid]: of its apps by package, and of the other cards by key. One window per app: the first card
 * in reading order that comes to it keeps it.
 */
fun DeckConfig.placement(grid: Grid, isInstalled: (String) -> Boolean): Pair<Map<String, CellRect>, Map<String, CellRect>> {
    val apps = LinkedHashMap<String, CellRect>()
    val rest = LinkedHashMap<String, CellRect>()
    cards(currentLayout, grid).entries.sortedWith(compareBy({ it.value.row }, { it.value.col })).forEach { (id, cell) ->
        val app = (id as? AppCardId)?.let(::appCard)?.appToShow { it !in apps && isInstalled(it) }
        if (app != null) apps[app] = cell else rest[id.key] = cell
    }
    return apps to rest
}
