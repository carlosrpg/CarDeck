package com.carlosrpg.cardeck.editor

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.cards.AppPicture
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.cards.CardContent
import com.carlosrpg.cardeck.cards.label
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.CardId
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.shell.title
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words

@Composable
internal fun CardId.title(config: DeckConfig): String = when (this) {
    is BuiltinCard -> stringResource(label)
    is AppCardId -> config.appCard(this)?.title().orEmpty()
}

/** The centre of the car's screen held so, in units: for what is drawn of the orientation that the screen does not have. */
internal val Grid.centre get() = if (this == Grid.PORTRAIT) PxRect(0, 0, 768, 1022) else PxRect(0, 0, 1068, 722)

/** What a card of this size takes there. */
internal fun Grid.place(size: CellSize): DpSize =
    toPx(CellRect(1, 1, size.cols, size.rows), centre, Space.gap.value.toInt()).let { DpSize(it.width.dp, it.height.dp) }

/**
 * A card as it is, with what it shows now, [size] units large and [scale] times that on the screen. It takes no touch: whatever is around
 * it does.
 */
@Composable
internal fun CardPicture(card: CardId, cells: CellSize, size: DpSize, config: DeckConfig, actions: CardActions, scale: Float = 1f) =
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * scale, 1f)) {
        Box(Modifier.size(size)) {
            Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
                when (card) {
                    is BuiltinCard -> CardContent(card, cells, actions)
                    is AppCardId -> AppCardPicture(card, config, actions, if (size.height < 200.dp) 48.dp else 72.dp)
                }
            }
            // Above the card's buttons, which would take the touch otherwise.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { })
        }
    }

/** An app's window cannot be drawn here: its icons stand for it, the one that is shown first. */
@Composable
private fun AppCardPicture(card: AppCardId, config: DeckConfig, actions: CardActions, icon: Dp) = DeckCard(Modifier.fillMaxSize()) {
    val installed by actions.apps.collectAsStateWithLifecycle()
    val def = config.appCard(card)
    val there = def?.apps.orEmpty().mapNotNull { name -> installed.find { it.packageName == name } }
    val shown = def?.appToShow { name -> there.any { it.packageName == name } }
    Column(Modifier.fillMaxSize(), spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        val app = there.find { it.packageName == shown }
        if (app == null) Glyph(DeckIcon.APPS, size = icon.value.toInt(), color = DeckTheme.colors.muted)
        else AppPicture(actions, app.packageName, app.name, icon)
        val others = there.size - 1
        val text = when {
            app == null -> stringResource(R.string.edit_no_app)
            others > 0 -> stringResource(R.string.edit_app_and_more, app.name, others)
            else -> app.name
        }
        Words(text, color = DeckTheme.colors.muted, align = TextAlign.Center, maxLines = 2)
    }
}
