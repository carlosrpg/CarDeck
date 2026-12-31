package com.carlosrpg.cardeck.cluster

import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words

/** What is on the cluster now, which can be other than the user's [choice], and the way there and back. [show] is a tap. */
@Composable
internal fun ClusterStatus(state: ClusterState, choice: ClusterView, show: (ClusterView) -> Unit) {
    val packages = LocalContext.current.packageManager
    fun label(packageName: String) = try {
        packages.getApplicationInfo(packageName, 0).loadLabel(packages).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
    Column(verticalArrangement = spacedBy(Space.gap)) {
        val name = stringResource(state.view.label)
        val problem = state.problem
        Words(
            when {
                state.phase == Phase.CHECKING || state.phase == Phase.OPENING -> stringResource(R.string.cluster_opening, name)
                state.phase == Phase.ON -> stringResource(R.string.cluster_on, name)
                state.phase == Phase.LEAVING -> stringResource(R.string.cluster_leaving)
                else -> stringResource(R.string.cluster_is_car)
            },
            bold = true,
        )
        if (problem != null) Words(
            stringResource(problem.text, remember(state.by) { state.by?.let { label(it) ?: it } }.orEmpty()),
            color = DeckTheme.colors.warning,
        )
        // The car does not tell when it leaves the view by itself.
        if (state.phase == Phase.ON) Words(stringResource(R.string.cluster_way_out), color = DeckTheme.colors.muted)
        Row(horizontalArrangement = spacedBy(Space.gap), verticalAlignment = Alignment.CenterVertically) {
            if (choice != ClusterView.CAR && state.view != choice) {
                BigButton(stringResource(R.string.cluster_show, stringResource(choice.label)), main = true) { show(choice) }
            }
            if (state.phase != Phase.CAR) BigButton(stringResource(R.string.cluster_give_back)) { show(ClusterView.CAR) }
        }
        if (remember { label(QUICK_SETTINGS) != null }) {
            Words(stringResource(R.string.cluster_quick_settings), color = DeckTheme.colors.muted)
        }
    }
}

@get:StringRes
private val ClusterView.label
    get() = when (this) {
        ClusterView.CAR -> R.string.cluster_car
        ClusterView.WAZE -> R.string.cluster_waze
        ClusterView.GOOGLE_MAPS -> R.string.cluster_google_maps
        ClusterView.WIDGETS -> R.string.cluster_widgets
    }

@get:StringRes
private val Problem.text
    get() = when (this) {
        Problem.NO_APP -> R.string.cluster_no_app
        Problem.NO_DISPLAY -> R.string.cluster_no_display
        Problem.CANNOT_SEE -> R.string.cluster_cannot_see
        Problem.TAKEN -> R.string.cluster_taken
        Problem.NO_ANSWER -> R.string.cluster_no_answer
        Problem.NOT_OPEN -> R.string.cluster_not_open
        Problem.MAP_TAKEN -> R.string.cluster_map_taken
        Problem.DID_NOT_OPEN -> R.string.cluster_did_not_open
        Problem.CLOSED -> R.string.cluster_closed
        Problem.LOST_DISPLAY -> R.string.cluster_lost_display
        Problem.REFUSED -> R.string.cluster_refused
        Problem.INTERRUPTED -> R.string.cluster_interrupted
        Problem.NO_WIDGETS -> R.string.cluster_no_widgets
    }
