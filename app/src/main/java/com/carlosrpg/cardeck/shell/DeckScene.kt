package com.carlosrpg.cardeck.shell

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.shell.lab.LabActivity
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
    private fun Strip() = Row(Modifier.fillMaxSize().background(Back).padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Words(stringResource(R.string.app_name), bold = true)
    }

    @Composable
    private fun Rail() = Column(Modifier.fillMaxSize().background(Back).padding(horizontal = 10.dp), verticalArrangement = spacedBy(8.dp)) {
        val button = Modifier.weight(1f).fillMaxWidth()
        BigButton(stringResource(R.string.rail_home), button, main = true, size = 16) { service.open(config) }
        BigButton(stringResource(R.string.rail_back), button, size = 16) { DeckAccessibilityService.running.value?.back() }
        BigButton(stringResource(R.string.lab_title_short), button, size = 16) {
            service.startActivity(Intent(service, LabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        BigButton(stringResource(R.string.leave), button, size = 16) { service.leave() }
    }

    @Composable
    private fun Dock() = Row(
        Modifier.fillMaxSize().background(Back).padding(14.dp), horizontalArrangement = spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        BigButton("‹", size = 32) { service.open(config.turn(-1)) }
        Words(config.currentLayout.run { name ?: id }, bold = true)
        BigButton("›", size = 32) { service.open(config.turn(1)) }
    }

    @Composable
    private fun Placeholder(key: String) = Box(
        Modifier.fillMaxSize().background(Card, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center,
    ) { Words(key) }

    @Composable
    private fun Missing(report: AppReport) = Column(
        Modifier.fillMaxSize().background(Card, RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Words(stringResource(if (report.outcome == Outcome.ON_CLUSTER) R.string.app_on_cluster else R.string.app_not_here, report.app))
        BigButton(stringResource(R.string.open_in_centre), main = true) { service.openInCentre(report.app) }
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
