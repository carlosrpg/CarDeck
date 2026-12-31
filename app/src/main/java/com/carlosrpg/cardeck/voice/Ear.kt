package com.carlosrpg.cardeck.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.messages.OwnApp
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The words of the driver, or the [problem] to tell them instead. */
data class Heard(val text: String? = null, @param:StringRes val problem: Int? = null)

interface Ear {
    /** What the driver has to do before anything here can turn speech into text; null: nothing. */
    @StringRes
    fun missing(): Int?
    fun canListen() = missing() == null

    /** One sentence; [onWords] gets the words so far, where they are known. Cancelled, it stops. */
    suspend fun listen(onWords: (String) -> Unit = {}): Heard
}

/**
 * Two ways to listen, without a key of the deck's own:
 * - QuickSettings, signed with the same key: on this car it knows how to hear while the car's own assistant holds the microphone. It
 *   stops when the deck asks for it, but an older one listens to the end of the sentence all the same;
 * - the speech recogniser of the system, when QuickSettings is not there or does not listen.
 *
 * [awake] starts the deck's service again: Android 11 gives a service the microphone only when it was started with a window showing.
 */
class CarEar(private val context: Context, private val scope: CoroutineScope, private val awake: () -> Unit) : Ear {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val quickSettings = OwnApp(context, QUICK_SETTINGS)

    /** The one before must have let go of the microphone first. */
    private val turn = Mutex()

    override fun missing() = when {
        quickSettingsHears() || canRecognise() -> null
        // The deck's own microphone would be of no use.
        !SpeechRecognizer.isRecognitionAvailable(context) -> R.string.talk_needs_quicksettings
        else -> R.string.talk_no_ear
    }

    override suspend fun listen(onWords: (String) -> Unit): Heard = turn.withLock {
        untilCall(audio::isInCall) { throughQuickSettings() ?: recogniser(onWords) } ?: Heard(problem = R.string.talk_in_call)
    }

    /** Installed, and with a microphone of its own. */
    private fun quickSettingsHears() = quickSettings.packageName()?.let(::hasMicrophone) == true

    private fun hasMicrophone(app: String) =
        context.packageManager.checkPermission(Manifest.permission.RECORD_AUDIO, app) == PackageManager.PERMISSION_GRANTED

    private fun canRecognise() = hasMicrophone(context.packageName) && SpeechRecognizer.isRecognitionAvailable(context)

    /** It chimes, turns the music down and gives up the microphone itself. Null when it cannot listen. */
    private suspend fun throughQuickSettings(): Heard? {
        if (!quickSettingsHears()) return null
        // The call waits for the whole sentence and cannot be cancelled: it is left behind, and what it still hears is dropped.
        val answer = scope.async(Dispatchers.IO) { ask("dictate") }
        try {
            val result = answer.await() ?: return null
            return if (result.getBoolean("ok")) heard(result.getString("text")) else null
        } catch (e: CancellationException) {
            // An older QuickSettings does not know it, and stops only at the end of the sentence.
            withContext(NonCancellable + Dispatchers.IO) { ask("stop") }
            throw e
        }
    }

    private fun ask(what: String): Bundle? =
        quickSettings.ask(what)?.onFailure { Log.w(TAG, "$what: ${it.javaClass.simpleName}") }?.getOrNull()

    private suspend fun recogniser(onWords: (String) -> Unit): Heard = withContext(Dispatchers.Main) {
        // Nothing is missing, and yet QuickSettings did not listen: it is not running.
        if (!canRecognise()) return@withContext Heard(problem = missing() ?: R.string.talk_start_quicksettings)
        awake()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(speech())
            // The recogniser may take the focus itself, which is no reason to stop. A call is, and is looked for apart.
            .setOnAudioFocusChangeListener { }.build()
        audio.requestAudioFocus(focus)
        val recogniser = SpeechRecognizer.createSpeechRecognizer(context)
        try {
            // One whose process dies says nothing more, and the music would wait for it.
            withTimeoutOrNull(LISTEN_MS) {
                suspendCancellableCoroutine { waiting ->
                    recogniser.setRecognitionListener(object : RecognitionListener {
                        override fun onResults(results: Bundle) = finish(heard(results.words()))
                        override fun onPartialResults(partialResults: Bundle) {
                            // Some still come after the stop.
                            if (waiting.isActive) partialResults.words()?.let(onWords)
                        }

                        override fun onError(error: Int) {
                            Log.w(TAG, "recogniser: $error")
                            finish(
                                when (error) {
                                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> heard(null)
                                    else -> Heard(problem = R.string.talk_ear_failed)
                                },
                            )
                        }

                        private fun finish(heard: Heard) {
                            if (waiting.isActive) waiting.resume(heard)
                        }

                        private fun Bundle.words() =
                            getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }

                        override fun onReadyForSpeech(params: Bundle?) = Unit
                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit
                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    })
                    recogniser.startListening(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1),
                    )
                }
            } ?: Heard(problem = R.string.talk_ear_failed)
        } finally {
            recogniser.destroy()
            audio.abandonAudioFocusRequest(focus)
        }
    }

    private companion object {
        const val TAG = "DeckEar"
        const val LISTEN_MS = 30_000L
        const val QUICK_SETTINGS = "com.carlosrpg.cherry.quicksettings.voice"
    }
}

private fun heard(text: String?) = text?.trim()?.ifEmpty { null }?.let { Heard(it) } ?: Heard(problem = R.string.talk_heard_nothing)

/** The channel of the driving directions: the music goes down under it, and the car has a volume of its own for it. */
internal const val SPEECH_USAGE = AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE

internal fun speech(): AudioAttributes =
    AudioAttributes.Builder().setUsage(SPEECH_USAGE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
