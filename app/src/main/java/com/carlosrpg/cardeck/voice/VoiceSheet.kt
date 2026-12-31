package com.carlosrpg.cardeck.voice

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words

/** A conversation by voice, at the foot of the screen. As high in every state, so that the button stays where it was. */
@Composable
internal fun VoiceSheet(state: VoiceState, modifier: Modifier, onListen: () -> Unit, onStop: () -> Unit, onClose: () -> Unit) =
    SheetFrame(stringResource(R.string.quick_voice), modifier, onClose) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 170.dp).semantics { liveRegion = LiveRegionMode.Polite },
            spacedBy(24.dp), Alignment.CenterVertically,
        ) {
            Orb(state)
            Column(Modifier.weight(1f), spacedBy(8.dp)) {
                val (small, large) = when (state) {
                    VoiceState.Unavailable -> null to stringResource(R.string.voice_not_ready)
                    VoiceState.Idle -> null to stringResource(R.string.voice_idle)
                    is VoiceState.Listening -> stringResource(R.string.voice_listening) to
                        state.heard.ifEmpty { stringResource(R.string.voice_example) }
                    is VoiceState.Working -> stringResource(R.string.voice_working) to state.heard
                    is VoiceState.Answer -> state.heard to state.text
                    VoiceState.Failed -> null to stringResource(R.string.voice_failed)
                }
                small?.let { Words(it, size = 20, bold = true, color = DeckTheme.colors.muted, maxLines = 2) }
                val hint = state is VoiceState.Listening && state.heard.isEmpty()
                Words(
                    large, size = TextSize.TITLE, bold = true, maxLines = 5,
                    color = if (hint) DeckTheme.colors.muted else DeckTheme.colors.text,
                )
            }
        }
        val wide = Modifier.fillMaxWidth().heightIn(min = 72.dp)
        when (state) {
            VoiceState.Unavailable -> BigButton(stringResource(R.string.close), wide, size = 21, onClick = onClose)
            is VoiceState.Listening, is VoiceState.Working -> BigButton(stringResource(R.string.cancel), wide, size = 21, onClick = onStop)
            else -> {
                val text = when (state) {
                    VoiceState.Failed -> R.string.try_again
                    is VoiceState.Answer -> R.string.voice_again
                    else -> R.string.voice_talk
                }
                BigButton(stringResource(text), wide, main = true, size = 21, icon = DeckIcon.VOICE, onClick = onListen)
            }
        }
    }

/** Rings go out from it while it listens, and one point goes around while it works. */
@Composable
private fun Orb(state: VoiceState) {
    val colors = DeckTheme.colors
    val listening = state is VoiceState.Listening
    val working = state is VoiceState.Working
    val (icon, ink) = when (state) {
        VoiceState.Failed -> DeckIcon.WARNING to colors.warning
        VoiceState.Unavailable -> DeckIcon.VOICE to colors.muted
        else -> DeckIcon.VOICE to if (listening) colors.onAccent else colors.accentText
    }
    Box(Modifier.size(150.dp), Alignment.Center) {
        if (listening || working) {
            val turn by rememberInfiniteTransition(label = "voice")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(1_800, easing = LinearEasing)), label = "turn")
            Box(Modifier.size(150.dp).drawBehind {
                val inner = 48.dp.toPx()
                val outer = size.minDimension / 2
                if (listening) repeat(2) { i ->
                    val at = (turn + i * .5f) % 1
                    drawCircle(colors.accent, inner + (outer - inner) * at, alpha = .35f * (1 - at))
                } else {
                    val stroke = Stroke(6.dp.toPx())
                    drawCircle(colors.track, inner + 10.dp.toPx(), style = stroke)
                    val r = inner + 10.dp.toPx()
                    drawArc(
                        colors.accent, turn * 360, 80f, false, center - Offset(r, r),
                        Size(2 * r, 2 * r), style = stroke,
                    )
                }
            })
        }
        Box(Modifier.size(96.dp).background(if (listening) colors.accent else colors.button, CircleShape), Alignment.Center) {
            Glyph(icon, size = 44, color = ink)
        }
    }
}
