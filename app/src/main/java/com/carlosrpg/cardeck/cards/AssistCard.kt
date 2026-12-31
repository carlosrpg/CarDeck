package com.carlosrpg.cardeck.cards

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.jconfig.carbus.carinfo.FcwLevel
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.Assist
import com.carlosrpg.cardeck.car.CONFIRM_MS
import com.carlosrpg.cardeck.car.CarGroup
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.car.label
import com.carlosrpg.cardeck.car.shown
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.theme.DeckCard
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Flag
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.press
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** [level]: what it says of itself when it is more than on or off. */
private class Aid(val icon: DeckIcon, val name: Int, val on: Boolean?, val level: Int? = null, val tap: suspend () -> Verdict)

/** What the car answered to a tap on [aid]. A new one each time, or a second question would not start its own time. */
private class Answer(val aid: Int, val text: Int, val millis: Long)

private const val REASON_MS = 5_000L

/** Four large places, two by two. The question before a safety function goes off, or why the car refuses, is in the one touched. */
@Composable
internal fun AssistCard(actions: CardActions) = DeckCard(Modifier.fillMaxSize(), BuiltinCard.ASSIST, stringResource(R.string.card_assist)) {
    val repo = actions.car
    val car = repo.shown(CarGroup.ASSIST)
    var answer by remember { mutableStateOf<Answer?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(answer) {
        delay(answer?.millis ?: return@LaunchedEffect)
        answer = null
    }
    DisposableEffect(repo) { onDispose(repo::forgetQuestion) }
    val warning = car.collisionWarning
    fun aid(icon: DeckIcon, name: Int, on: Boolean?, assist: Assist) = Aid(icon, name, on) { repo.setAssist(assist, on != true) }
    val aids = listOf(
        aid(DeckIcon.BRAKE, R.string.assist_brake, car.aeb, Assist.AEB),
        Aid(DeckIcon.WARNING, R.string.assist_collision, warning?.let { it != FcwLevel.OFF }, warning?.label, repo::cycleCollisionWarning),
        aid(DeckIcon.AUTO_HOLD, R.string.car_auto_hold, car.autoHold, Assist.AUTO_HOLD),
        aid(DeckIcon.LANE, R.string.assist_lane, car.laneKeep, Assist.LANE),
    )
    val names = aids.map { stringResource(it.name) }
    val states = aids.map { it.state() }
    aids.chunked(2).forEachIndexed { y, row ->
        Row(Modifier.weight(1f), spacedBy(8.dp)) {
            row.forEachIndexed { x, aid ->
                val index = y * 2 + x
                AidTile(aid, names, states, answer?.takeIf { it.aid == index }?.text, Modifier.weight(1f).fillMaxHeight()) {
                    scope.launch {
                        answer = when (val verdict = aid.tap()) {
                            is Verdict.Allowed -> verdict.hint?.let { Answer(index, it.text, REASON_MS) }
                            Verdict.Confirm -> Answer(index, R.string.confirm_off, CONFIRM_MS)
                            is Verdict.Refused -> Answer(index, verdict.reason.text, REASON_MS)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Aid.state() = stringResource(level ?: when (on) {
    true -> R.string.active
    false -> R.string.inactive
    null -> R.string.unavailable
})

/** [names] and [states] of all the tiles, for letters of one size. */
@Composable
private fun AidTile(aid: Aid, names: List<String>, states: List<String>, answer: Int?, modifier: Modifier, onClick: () -> Unit) {
    val colors = DeckTheme.colors
    val shape = DeckTheme.style.tile
    val state = aid.state()
    val name = stringResource(aid.name)
    BoxWithConstraints(
        modifier.press(shape, colors.button, aid.on != null, Role.Switch, aid.on, onClick)
            .then(if (answer != null) Modifier.border(3.dp, colors.accent2, shape) else Modifier)
            .semantics { stateDescription = state }.padding(horizontal = 12.dp, vertical = 9.dp),
        Alignment.Center,
    ) {
        if (answer != null) {
            val live = Modifier.fillMaxSize().semantics { liveRegion = LiveRegionMode.Polite }
            return@BoxWithConstraints FittedWords(
                stringResource(answer), live, maxLines = 4, bold = true, align = TextAlign.Center,
            )
        }
        if (maxHeight >= 108.dp && maxHeight >= maxWidth * .85f) {
            // A tall tile: with the state at the top and the name at the foot most of it would be empty.
            val icon = (maxHeight.value - 80).toInt().coerceIn(32, 60)
            return@BoxWithConstraints Column(verticalArrangement = spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Glyph(aid.icon, size = icon)
                FittedWords(name, Modifier.fillMaxWidth(), 20, bold = true, align = TextAlign.Center, alike = names)
                Flag(aid.on, text = state, alike = states)
            }
        }
        val narrow = maxWidth < 120.dp
        Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (!narrow) Glyph(aid.icon, size = 28)
                Flag(aid.on, text = state, alike = states)
            }
            FittedWords(name, Modifier.fillMaxWidth(), bold = true, alike = names)
        }
    }
}
