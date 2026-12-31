package com.carlosrpg.cardeck.voice

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class LiveVoiceTest {
    private class Fake : Ear {
        var can = true
        val heard = CompletableDeferred<Heard>()
        override fun canListen() = can
        override suspend fun listen(onWords: (String) -> Unit): Heard {
            onWords("abrir")
            return heard.await()
        }
    }

    private val ear = Fake()
    private val told = mutableListOf<Int>()
    private val done = mutableListOf<String>()
    private val voice = Voice(CoroutineScope(Dispatchers.Unconfined), ear = ear, tell = told::add) { done += it; "ok" }

    @Test
    fun `what was heard is done once and answered`() {
        voice.listen()
        assertThat(voice.state.value).isEqualTo(VoiceState.Listening("abrir"))
        ear.heard.complete(Heard("abrir waze"))
        assertThat(voice.state.value).isEqualTo(VoiceState.Answer("abrir waze", "ok"))
        assertThat(done).containsExactly("abrir waze")
    }

    @Test
    fun `stopped, nothing is done with what is heard later`() {
        voice.listen()
        voice.stop()
        ear.heard.complete(Heard("abrir waze"))
        assertThat(voice.state.value).isEqualTo(VoiceState.Idle)
        assertThat(done).isEmpty()
    }

    @Test
    fun `it says when nothing was heard, and when nothing can listen`() {
        voice.listen()
        ear.heard.complete(Heard(problem = 7))
        assertThat(voice.state.value).isEqualTo(VoiceState.Failed)
        assertThat(told).containsExactly(7)
        ear.can = false
        voice.listen()
        assertThat(voice.state.value).isEqualTo(VoiceState.Unavailable)
    }

    @Test
    fun `a call ends it, and in a call it does not begin`() = runBlocking {
        var calls = 0
        assertThat(untilCall({ false }) { "said" }).isEqualTo("said")
        assertThat(untilCall({ true }) { calls++ }).isNull()
        assertThat(calls).isEqualTo(0)
        var asked = 0
        assertThat(untilCall<String>({ asked++ > 1 }) { awaitCancellation() }).isNull()
    }

    @Test
    fun `the marks of the synthesizer never come from a message`() {
        assertThat(speakable(" oi [p500]\n tudo  bem ")).isEqualTo("oi (p500) tudo bem")
    }

    @Test
    fun `it listens only after what is read aloud has stopped`() {
        val silent = CompletableDeferred<Unit>()
        val voice = Voice(CoroutineScope(Dispatchers.Unconfined), ear = ear, hush = { silent.await() }) { "ok" }
        voice.listen()
        assertThat(voice.state.value).isEqualTo(VoiceState.Listening())
        silent.complete(Unit)
        assertThat(voice.state.value).isEqualTo(VoiceState.Listening("abrir"))
    }

    @Test
    fun `an end from the text before is not the end of this one`() = runBlocking {
        val second = Utterance()
        second.on(PLAY_INTERRUPTED)
        second.on(PLAY_COMPLETED)
        assertThat(second.end.isCompleted).isFalse()
        second.on(PLAY_BEGIN)
        second.on(PLAY_COMPLETED)
        assertThat(second.end.await()).isEqualTo(Said.READ)
        val broken = Utterance()
        broken.on(PLAY_BEGIN)
        broken.on(PLAY_INTERRUPTED)
        assertThat(broken.end.await()).isEqualTo(Said.STOPPED)
    }
}
