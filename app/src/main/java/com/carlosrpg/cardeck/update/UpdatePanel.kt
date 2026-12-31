package com.carlosrpg.cardeck.update

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.ProgressLine
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words

/** On the way to the offer of a newer version, while there is one. */
@Composable
internal fun UpdateDot(modifier: Modifier) {
    val state by LocalContext.current.deck.updater.state.collectAsStateWithLifecycle()
    val offer = state as? UpdateState.Offer ?: return
    val text = stringResource(R.string.update_offer, offer.update.version)
    Box(modifier.size(16.dp).background(DeckTheme.colors.accent, CircleShape).semantics { contentDescription = text })
}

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
            Install(R.string.update_install, onInstall)
        }
        is UpdateState.Loading -> {
            Words(stringResource(R.string.update_loading, state.update.version, state.percent), size = 20, bold = true)
            ProgressLine(state.percent / 100f)
        }
        is UpdateState.Asking -> {
            Words(stringResource(R.string.update_asking), color = colors.muted)
            // The file is here already.
            Install(R.string.update_ask_again, onInstall)
        }
    }
}

@Composable
private fun Install(@StringRes text: Int, onInstall: () -> Unit) =
    BigButton(stringResource(text), Modifier.fillMaxWidth().height(80.dp), main = true, onClick = onInstall)
