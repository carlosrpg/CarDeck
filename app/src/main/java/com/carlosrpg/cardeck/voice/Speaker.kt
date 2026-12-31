package com.carlosrpg.cardeck.voice

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What became of a text. [STOPPED]: something else spoke, or it fell silent, before the end. [BUSY]: a sound that may not be interrupted.
 * [problem]: what to tell the driver.
 */
enum class Said(@param:StringRes val problem: Int? = null) {
    READ, STOPPED, NO_VOICE(R.string.talk_no_voice), BUSY(R.string.talk_busy), IN_CALL(R.string.talk_in_call)
}

/**
 * Reads aloud with the car's own voice, or with Android's where the car has none. The car's own makes the sound in the car; whether
 * Android's does depends on the one that is installed.
 */
class Speaker(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val car = CarVoice(context)

    /** Cancelled, it is silent at once. */
    suspend fun say(text: String): Said = untilCall(audio::isInCall) {
        car.say(text, SPEECH_USAGE).takeIf { it != Said.NO_VOICE } ?: system(text)
    } ?: Said.IN_CALL

    /** The one of Android, which leaves the audio focus to the app. */
    private suspend fun system(text: String): Said {
        val ready = CompletableDeferred<Boolean>()
        val voice = TextToSpeech(context) { ready.complete(it == TextToSpeech.SUCCESS) }
        val done = CompletableDeferred<Said>()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(speech())
            // Somebody else speaks now: the driver can ask again.
            .setOnAudioFocusChangeListener { if (it < 0) done.complete(Said.STOPPED) }.build()
        try {
            // An engine that dies says nothing more: without a limit the music would stay turned down.
            if (withTimeoutOrNull(READY_MS) { ready.await() } != true) return Said.NO_VOICE
            if (voice.setLanguage(Locale.getDefault()) < TextToSpeech.LANG_AVAILABLE) return Said.NO_VOICE
            voice.setAudioAttributes(speech())
            voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) {
                    done.complete(Said.READ)
                }

                override fun onStop(id: String, interrupted: Boolean) {
                    done.complete(Said.STOPPED)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String) {
                    done.complete(Said.NO_VOICE)
                }
            })
            if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return Said.BUSY
            val short = text.take(TextToSpeech.getMaxSpeechInputLength())
            if (voice.speak(short, TextToSpeech.QUEUE_FLUSH, Bundle(), "deck") != TextToSpeech.SUCCESS) return Said.NO_VOICE
            return withTimeoutOrNull(longest(short)) { done.await() } ?: Said.STOPPED
        } finally {
            voice.shutdown()
            audio.abandonAudioFocusRequest(focus)
        }
    }
}

/** A call, or one that rings. Whether the car tells Android of the calls of a phone is not yet seen on the car. */
internal val AudioManager.isInCall get() = mode != AudioManager.MODE_NORMAL

/** Runs [block], but not in a call: null when there is one, also when it begins meanwhile, and [block] is cancelled then. */
internal suspend fun <T : Any> untilCall(inCall: () -> Boolean, block: suspend () -> T): T? = coroutineScope {
    if (inCall()) return@coroutineScope null
    val work = async { block() }
    val watch = launch {
        // Android 11 has no event for it.
        while (!inCall()) delay(CALL_MS)
        work.cancel()
    }
    try {
        work.await()
    } catch (_: CancellationException) {
        // Of the call, unless this whole thing was cancelled.
        ensureActive()
        null
    } finally {
        watch.cancel()
    }
}

private const val CALL_MS = 300L
private const val READY_MS = 4_000L

/** In ms, by a slow voice: after that the end of [text] was lost. */
internal fun longest(text: String) = 150L * text.length + 6_000L
