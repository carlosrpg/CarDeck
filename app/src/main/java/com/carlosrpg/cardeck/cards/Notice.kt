package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.RailButton
import com.carlosrpg.cardeck.theme.Space

/** Something that a card without content offers, on a button. */
internal class Way(val icon: DeckIcon, val text: String, val go: () -> Unit)

/** What a card says when it has nothing to show, and the ways on from there, in any shape a card has. */
@Composable
internal fun Notice(icon: DeckIcon, text: String, actions: CardActions, vararg ways: Way) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val muted = DeckTheme.colors.muted
    val texts = ways.map { it.text }
    val buttonsFirst = ways.isNotEmpty() && actions.driver == DriverSide.LEFT
    if (maxHeight < 100.dp) Row(Modifier.fillMaxSize(), spacedBy(Space.gap), Alignment.CenterVertically) {
        val words = @Composable { FittedWords(text, Modifier.weight(1f), maxLines = 2, bold = true, color = muted) }
        // Too low for a name under each icon.
        val buttons = @Composable { ways.forEach { IconButton(it.icon, it.text, Modifier.height(Space.touch), onClick = it.go) } }
        if (buttonsFirst) buttons() else Glyph(icon, Modifier.padding(start = 6.dp), size = 30, color = muted)
        words()
        if (buttonsFirst) Glyph(icon, Modifier.padding(end = 6.dp), size = 30, color = muted) else buttons()
    } else if (maxWidth > maxHeight * 2.2f) Row(Modifier.fillMaxSize(), spacedBy(Space.gap), Alignment.CenterVertically) {
        // Two buttons leave no room for the picture on a card half as wide as the screen.
        val picture = @Composable { if (this@BoxWithConstraints.maxWidth > 500.dp || ways.size < 2) Glyph(icon, size = 48, color = muted) }
        val size = Modifier.size(if (this@BoxWithConstraints.maxWidth > 500.dp) 150.dp else 96.dp, 92.dp)
        val buttons = @Composable { ways.forEach { WayButton(it, texts, size) } }
        if (buttonsFirst) buttons() else picture()
        FittedWords(text, Modifier.weight(1f).padding(horizontal = 8.dp), 22, maxLines = 3, bold = true, color = muted)
        if (buttonsFirst) picture() else buttons()
    } else Column(Modifier.fillMaxSize(), spacedBy(8.dp), Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f), spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Glyph(icon, size = if (this@BoxWithConstraints.maxHeight < 180.dp) 30 else 44, color = muted)
            FittedWords(
                text, Modifier.weight(1f, fill = false).fillMaxWidth(), maxLines = 4, bold = true, color = muted, align = TextAlign.Center,
            )
        }
        // Side by side they are narrow, and a name may take two lines.
        val high = if (ways.size > 1) 88.dp else 76.dp
        if (ways.isNotEmpty()) Row(Modifier.fillMaxWidth().height(high), spacedBy(8.dp)) {
            ways.toList().toDriver(actions).forEach { WayButton(it, texts, Modifier.weight(1f).height(high)) }
        }
    }
}

@Composable
private fun WayButton(way: Way, texts: List<String>, modifier: Modifier) =
    RailButton(way.icon, way.text, modifier, onCard = true, alike = texts, onClick = way.go)
