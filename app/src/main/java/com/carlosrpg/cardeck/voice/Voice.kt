package com.carlosrpg.cardeck.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the driver sees of a conversation by voice. */
sealed interface VoiceState {
    /** This version cannot listen yet. */
    data object Unavailable : VoiceState
    data object Idle : VoiceState

    /** [heard]: the words so far. */
    data class Listening(val heard: String = "") : VoiceState
    data class Working(val heard: String) : VoiceState
    data class Answer(val heard: String, val text: String) : VoiceState
    data object Failed : VoiceState
}

/** **No voice yet, only its interface**: [sample], a question and its answer, is of the simulation. Without it the state never changes. */
class Voice(private val scope: CoroutineScope, private val sample: Pair<String, String>? = null) {
    private val _state = MutableStateFlow(if (sample == null) VoiceState.Unavailable else VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state.asStateFlow()
    private var work: Job? = null

    fun listen() {
        val (question, answer) = sample ?: return
        work?.cancel()
        work = scope.launch {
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

    fun stop() {
        work?.cancel()
        if (sample != null) _state.value = VoiceState.Idle
    }
}
