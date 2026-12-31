package com.carlosrpg.cardeck.update

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.ProgressLine
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words

/** The offer of a newer version, for the settings. With none, how the deck looks for one. */
@Composable
internal fun UpdatePanel(state: UpdateState, onInstall: () -> Unit) = Column(Modifier.fillMaxWidth(), spacedBy(Space.gap)) {
    val colors = DeckTheme.colors
    when (state) {
        UpdateState.None -> Words(stringResource(R.string.update_none), color = colors.muted)
        is UpdateState.Offer -> {
            Words(stringResource(R.string.update_offer, state.update.version), size = 20, bold = true)
            val problem = state.problem
            if (problem == null) Words(stringResource(R.string.update_how), color = colors.muted)
            else Words(stringResource(problem.text), color = colors.warning)
            Install(onInstall)
        }
        is UpdateState.Loading -> {
            Words(stringResource(R.string.update_loading, state.update.version, state.percent), size = 20, bold = true)
            ProgressLine(state.percent / 100f)
        }
        is UpdateState.Asking -> {
            Words(stringResource(R.string.update_asking), color = colors.muted)
            Install(onInstall)
        }
    }
}

@Composable
private fun Install(onInstall: () -> Unit) =
    BigButton(stringResource(R.string.update_install), Modifier.fillMaxWidth().height(80.dp), main = true, onClick = onInstall)
