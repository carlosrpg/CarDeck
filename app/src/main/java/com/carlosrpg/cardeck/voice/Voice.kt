package com.carlosrpg.cardeck.voice

import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the driver sees of a conversation by voice. */
sealed interface VoiceState {
    data object Idle : VoiceState

    /** [heard]: the words so far. */
    data class Listening(val heard: String = "") : VoiceState
    data class Working(val heard: String) : VoiceState
    data class Answer(val heard: String, val text: String) : VoiceState

    /** Nothing was heard, and [problem] says why. */
    data class Trouble(@param:StringRes val problem: Int) : VoiceState
}

/**
 * The Voice button: one sentence, which [obey] carries out and answers in words. [sample], a question and its answer, is of the simulation.
 * [hush] ends what is being read aloud, or the ear would hear it.
 */
class Voice(
    private val scope: CoroutineScope, private val sample: Pair<String, String>? = null, private val ear: Ear? = null,
    private val hush: suspend () -> Unit = {}, private val obey: (String) -> String = { "" },
) {
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state.asStateFlow()
    private var work: Job? = null

    fun listen() {
        work?.cancel()
        if (sample != null) work = scope.launch { rehearse(sample) }
        if (ear == null) return
        // Asked at each tap: QuickSettings may have been installed, or the microphone granted, since.
        val missing = ear.missing()
        if (missing != null) _state.value = VoiceState.Trouble(missing) else work = scope.launch { hear(ear) }
    }

    fun stop() {
        work?.cancel()
        _state.value = VoiceState.Idle
    }

    private suspend fun hear(ear: Ear) {
        _state.value = VoiceState.Listening()
        hush()
        val heard = ear.listen { _state.value = VoiceState.Listening(it) }
        _state.value = heard.text?.let { VoiceState.Answer(it, obey(it)) }
            ?: VoiceState.Trouble(heard.problem ?: R.string.talk_heard_nothing)
    }

    private suspend fun rehearse(sample: Pair<String, String>) {
        val (question, answer) = sample
        _state.value = VoiceState.Listening()
        delay(1_500)
        val words = question.split(' ')
        for (i in words.indices) {
            _state.value = VoiceState.Listening(words.take(i + 1).joinToString(" "))
            delay(250)
        }
        _state.value = VoiceState.Working(question)
        delay(1_800)
        _state.value = VoiceState.Answer(question, answer)
    }
}
