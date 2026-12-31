package com.carlosrpg.cardeck.update

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.ProgressLine
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words
import kotlinx.coroutines.launch

/** On the way to the offer of a newer version, while there is one. */
@Composable
internal fun UpdateDot(modifier: Modifier) {
    val state by LocalContext.current.deck.updater.state.collectAsStateWithLifecycle()
    val offer = state as? UpdateState.Offer ?: return
    val text = stringResource(R.string.update_offer, offer.update.version)
    Box(modifier.size(16.dp).background(DeckTheme.colors.accent, CircleShape).semantics { contentDescription = text })
}

/** The offer of version [version], at the foot of the deck. */
@Composable
internal fun UpdateSheet(version: String, modifier: Modifier, onLater: () -> Unit, onInstall: () -> Unit) =
    SheetFrame(stringResource(R.string.update_deck_title, version), modifier, onLater) {
        Words(stringResource(R.string.update_deck_how), size = 20)
        Row(Modifier.fillMaxWidth().height(80.dp), spacedBy(Space.gap)) {
            val button = Modifier.weight(1f).fillMaxHeight()
            BigButton(stringResource(R.string.update_later), button, onClick = onLater)
            BigButton(stringResource(R.string.update_now), button, main = true, onClick = onInstall)
        }
    }

/** The offer of a newer version, for the settings. With none, how the deck looks for one. [onSearch] null: this build never looks. */
@Composable
internal fun UpdatePanel(
    state: UpdateState, onInstall: () -> Unit, onSearch: (suspend () -> Look)?,
) = Column(Modifier.fillMaxWidth(), spacedBy(Space.gap)) {
    val colors = DeckTheme.colors
    when (state) {
        UpdateState.None -> Words(stringResource(R.string.update_none), color = colors.muted)
        is UpdateState.Offer -> {
            Words(stringResource(R.string.update_offer, state.update.version), size = 20, bold = true)
            val problem = state.problem
            val how = if (state.ready) R.string.update_ready_how else R.string.update_how
            if (problem == null) Words(stringResource(how), color = colors.muted)
            else Words(stringResource(problem.text), color = colors.warning)
            Install(if (state.ready) R.string.update_now else R.string.update_install, onInstall)
        }
        is UpdateState.Loading -> {
            val percent = state.percent
            val version = state.update.version
            Words(
                if (percent == null) stringResource(R.string.update_preparing, version)
                else stringResource(R.string.update_loading, version, percent),
                size = 20, bold = true,
            )
            if (percent != null) ProgressLine(percent / 100f)
        }
        is UpdateState.Asking -> {
            Words(stringResource(R.string.update_asking), color = colors.muted)
            // The file is here already.
            Install(R.string.update_ask_again, onInstall)
        }
    }
    if (onSearch != null) Search(onSearch)
}

/** The answer is for now: it goes with the page. */
@Composable
private fun Search(onSearch: suspend () -> Look) {
    val scope = rememberCoroutineScope()
    var look by remember { mutableStateOf<Look?>(null) }
    BigButton(stringResource(R.string.update_search), Modifier.fillMaxWidth().height(72.dp), enabled = look != Look.LOOKING) {
        look = Look.LOOKING
        scope.launch { look = onSearch() }
    }
    look?.let {
        Words(
            stringResource(it.text), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, 20,
            color = if (it == Look.NO_ANSWER) DeckTheme.colors.warning else DeckTheme.colors.text,
        )
    }
}

@Composable
private fun Install(@StringRes text: Int, onInstall: () -> Unit) =
    BigButton(stringResource(text), Modifier.fillMaxWidth().height(80.dp), main = true, onClick = onInstall)
