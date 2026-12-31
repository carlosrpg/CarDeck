package com.carlosrpg.cardeck.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the synthesizer tells of one text. Its events do not say of which: an end before this one [began] is that of the text before. */
internal class Utterance {
    private var began = false
    val end = CompletableDeferred<Said>()

    @Synchronized
    fun on(code: Int) {
        when (code) {
            PLAY_BEGIN -> began = true
            PLAY_COMPLETED -> if (began) end.complete(Said.READ)
            PLAY_INTERRUPTED -> if (began) end.complete(Said.STOPPED)
        }
    }
}

/**
 * The car's own speech synthesizer, the one its built-in assistant speaks through: the head unit has no text-to-speech engine of Android.
 * It speaks the language that the car is set to and takes the audio focus itself while it speaks. As in QuickSettings, where it works.
 *
 * Plain binder calls: a session is opened once with a listener, then each text is started on it and the listener says when it was spoken.
 */
internal class CarVoice(private val context: Context) {
    private val id = context.packageName + System.currentTimeMillis()
    private var connection: ServiceConnection? = null
    private var service: IBinder? = null
    private var isOpen = false
    @Volatile private var current: Utterance? = null

    private val listener = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in PLAY_BEGIN..PROGRESS) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(LISTENER)
            current?.on(code)
            reply?.writeNoException()
            return true
        }
    }

    /** Returns when [text] is over, on [usage] of the audio attributes. No voice: the car has none, or it refused. */
    suspend fun say(text: String, usage: Int): Said {
        val binder = bind() ?: return Said.NO_VOICE
        val utterance = Utterance()
        var said: Said? = null
        try {
            val refused = withContext(Dispatchers.IO) {
                // Opening a session loads the voice, so it is kept.
                if (!isOpen) {
                    val answer = call(binder, CREATE_SESSION) {
                        writeInt(usage)
                        writeStrongBinder(listener)
                        writeInt(0) // not the car's own assistant: the service takes the audio focus for us
                    }
                    if (answer != 0) return@withContext answer
                    isOpen = true
                }
                current = utterance
                call(binder, START_SPEAK) { writeString(speakable(text)) }
            }
            if (refused != 0) return failed("refused $refused")
            // A lost "completed" must not leave it speaking for ever.
            said = withTimeoutOrNull(longest(text)) { utterance.end.await() }
            return said ?: Said.STOPPED
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            return failed(e.javaClass.simpleName)
        } catch (e: RemoteException) {
            return failed(e.javaClass.simpleName)
        } finally {
            current = null
            if (said != Said.READ) withContext(NonCancellable + Dispatchers.IO) { runCatching { call(binder, STOP_SPEAK) } }
        }
    }

    private fun failed(why: String): Said {
        Log.w(TAG, why)
        isOpen = false
        return Said.NO_VOICE
    }

    /** Null when the car has no such service, or it does not answer. */
    private suspend fun bind(): IBinder? {
        service?.takeIf { it.isBinderAlive }?.let { return it }
        connection?.let { runCatching { context.unbindService(it) } }
        isOpen = false
        val bound = CompletableDeferred<IBinder?>()
        val new = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = binder
                isOpen = false
                bound.complete(binder)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
            }

            override fun onNullBinding(name: ComponentName) {
                bound.complete(null)
            }
        }
        connection = new
        val intent = Intent(ACTION).setPackage(PACKAGE)
        val asked = runCatching { context.bindService(intent, new, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        return if (asked) withTimeoutOrNull(BIND_MS) { bound.await() } else null
    }

    /** One call on this session: its id, then [args]. The service's answer, 0 for done. */
    private fun call(binder: IBinder, code: Int, args: Parcel.() -> Unit = {}): Int {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE)
            data.writeInt(1) // the session id follows
            data.writeString(id)
            data.args()
            binder.transact(code, data, reply, 0)
            reply.readException()
            return reply.readInt()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private companion object {
        const val TAG = "DeckCarVoice"
        const val PACKAGE = "com.iflytek.cutefly.speechclient.hmi"
        const val ACTION = "com.iflytek.autofly.TtsService"
        const val SERVICE = "com.iflytek.autofly.voicecore.aidl.ITtsSvc"
        const val LISTENER = "com.iflytek.autofly.voicecore.aidl.ITtsStateListener"
        const val CREATE_SESSION = 1
        const val START_SPEAK = 3
        const val STOP_SPEAK = 6
        const val BIND_MS = 3_000L
    }
}

internal const val PLAY_BEGIN = 1
internal const val PLAY_COMPLETED = 2
internal const val PLAY_INTERRUPTED = 3
private const val PROGRESS = 4

/** As the synthesizer takes it: square brackets are its control marks, so none may come from a message. */
internal fun speakable(text: String) = text.replace('[', '(').replace(']', ')').replace(Regex("\\s+"), " ").trim()
