package com.carlosrpg.cardeck.cards

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CONFIRM_MS
import com.carlosrpg.cardeck.car.Verdict
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.press
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REASON_MS = 5_000L

/** What the car answered to a tap. [at]: the text that names what was touched. */
internal class Answer(val at: Int, @param:StringRes val text: Int, val millis: Long)

/** Null: it went through, and there is nothing to say. */
internal fun answerTo(at: Int, verdict: Verdict): Answer? = when (verdict) {
    is Verdict.Allowed -> verdict.hint?.let { Answer(at, it.text, REASON_MS) }
    Verdict.Confirm -> Answer(at, R.string.confirm_off, CONFIRM_MS)
    is Verdict.Refused -> Answer(at, verdict.reason.text, REASON_MS)
}

/** The last answer to a tap on a card, for as long as it stands: it is shown where the finger was, not in the status strip. */
internal class Answers(private val scope: CoroutineScope) {
    private var last by mutableStateOf<Answer?>(null)

    operator fun get(at: Int) = last?.takeIf { it.at == at }?.text

    fun tell(at: Int, control: suspend () -> Verdict) {
        scope.launch {
            val answer = answerTo(at, control())
            last = answer
            delay(answer?.millis ?: return@launch)
            // Not a newer one, which has its own time.
            if (last === answer) last = null
        }
    }

    fun forget() {
        last = null
    }
}

@Composable
internal fun rememberAnswers(): Answers {
    val scope = rememberCoroutineScope()
    return remember { Answers(scope) }
}

@Composable
internal fun AnswerWords(text: Int, modifier: Modifier = Modifier) = FittedWords(
    stringResource(text), modifier.fillMaxSize().semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 4, bold = true,
    align = TextAlign.Center,
)

/** [content], or for a while in its place what the car answered to a tap on one of [at]. A tap on the answer brings the content back. */
@Composable
internal fun Answering(answers: Answers, vararg at: Int, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    val text = at.toList().firstNotNullOfOrNull { answers[it] }
    if (text == null) content(modifier) else {
        val colors = DeckTheme.colors
        val shape = DeckTheme.style.tile
        AnswerWords(text, modifier.press(shape, colors.button, onClick = answers::forget).border(3.dp, colors.accent2, shape).padding(5.dp))
    }
}
