package com.carlosrpg.cardeck.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.core.net.toUri
import app.jconfig.carbus.media.CarMedia
import app.jconfig.carbus.media.CarMediaAction
import app.jconfig.carbus.media.CarMediaState
import app.jconfig.carbus.media.CarMediaTrack
import app.jconfig.carbus.media.CarPlayStatus
import com.carlosrpg.cardeck.notifications.DeckNotificationListener
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What is playing, from two feeds that never overlap: the media sessions of the apps on the head unit, which need the notification
 * access of [DeckNotificationListener], and [car], the head unit's own sources (Bluetooth, USB, CarPlay, Android Auto, radio), which
 * never have a session. Commands go out only from a tap, through [send]. [car] is null when the vendor's bus could not be started.
 */
class MediaRepository(private val context: Context, private val scope: CoroutineScope, private val car: CarMedia?) {
    private val sessions by lazy { context.getSystemService(MediaSessionManager::class.java) }
    private val listener = ComponentName(context, DeckNotificationListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { context.getSharedPreferences("media", Context.MODE_PRIVATE) }

    /** Something changed: do not wait for the next look. */
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val startedAt = now()

    /** An app's session. Its data, with a picture, is read again only when the app says that it changed. */
    private inner class Session(val controller: MediaController) : MediaController.Callback() {
        @Volatile private var data: MediaMetadata? = null
        @Volatile private var pictured: MediaMetadata? = null
        @Volatile private var picture: ImageBitmap? = null

        init {
            controller.registerCallback(this, main)
            data = controller.metadata
        }

        val state: PlaybackState? get() = controller.playbackState
        val title get() = data.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            data = metadata
            wake.trySend(Unit)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            wake.trySend(Unit)
        }

        override fun onSessionDestroyed() {
            wake.trySend(Unit)
        }

        /** By URI it comes from another app's provider, which cannot be cut short: one at a time, and the card does not wait long for it. */
        private suspend fun look(data: MediaMetadata?) {
            val bitmap = ART_KEYS.firstNotNullOfOrNull { data?.getBitmap(it) }
            val uri = if (bitmap == null) ART_URI_KEYS.firstNotNullOfOrNull { data?.getString(it) } else null
            picture = bitmap?.bounded()
            // Looked for again at the next read.
            if (uri != null && loading?.isActive == true) return
            pictured = data
            if (uri == null) return
            val load = scope.launch(Dispatchers.IO) {
                val art = fromUri(uri)
                if (pictured === data) picture = art
                wake.trySend(Unit)
            }
            loading = load
            withTimeoutOrNull(COVER_MS) { load.join() }
        }

        suspend fun track(state: PlaybackState?): Track {
            val data = data
            if (data !== pictured) look(data)
            return Track(
                nameOf(controller.packageName), controller.packageName, title,
                data.text(
                    MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
                ),
                picture, state.plays || state.loads, state?.position?.takeIf { it >= 0 }, state?.lastPositionUpdateTime?.takeIf { it > 0 } ?: now(),
                state?.playbackSpeed ?: 1f, data?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 },
                takes(state?.actions ?: 0),
            )
        }
    }

    // These are only touched by the one reader of [state].
    private val known = LinkedHashMap<MediaSession.Token, Session>()
    private var listening = false
    private var loading: Job? = null

    /** The app's session that was chosen last. Its data goes with [release], but not its place. */
    private var shown: MediaController? = null
    private var place: CarPlace? = null
    private var carArt: Pair<Any, ImageBitmap?>? = null

    /** A read of the car that timed out may still be blocked in its service: wait on it, don't stack more. */
    private var reading: Deferred<Pair<CarMediaState, ImageBitmap?>?>? = null
    private var stuck = false

    /** What a tap is for: the session or the car's source on the card. */
    @Volatile private var target: Any? = null
    private var sending: Job? = null

    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { wake.trySend(Unit) }

    /** Read only while something collects it: at every change of an app, and every two seconds, because the car's sources tell nothing. */
    val state: StateFlow<MediaState> = flow {
        try {
            while (true) {
                emit(read())
                withTimeoutOrNull(POLL_MS) { wake.receive() }
            }
        } finally {
            release()
        }
    }.flowOn(Dispatchers.IO.limitedParallelism(1)).stateIn(scope, SharingStarted.WhileSubscribed(KEEP_MS), MediaState())

    /** From a tap. To the car one at a time: a call into its service may never return, and taps must not pile up behind it. */
    fun send(command: MediaCommand) {
        val target = target
        val toCar = target is CarMediaState
        if (toCar && sending?.isActive == true) return
        val job = scope.launch(Dispatchers.IO) {
            when (target) {
                is MediaController -> target.transportControls.run {
                    when (command) {
                        MediaCommand.PLAY -> play()
                        MediaCommand.PAUSE -> pause()
                        MediaCommand.PREVIOUS -> skipToPrevious()
                        MediaCommand.NEXT -> skipToNext()
                    }
                }
                is CarMediaState -> car?.send(target, CarMediaAction.valueOf(command.name))
            }
            scope.launch {
                delay(SETTLE_MS)
                wake.trySend(Unit)
            }
        }
        if (toCar) sending = job
    }

    private suspend fun read(): MediaState {
        val all = activeSessions()
        val states = all.associateWith { it.state }
        val last = all.find { it.controller.sessionToken == shown?.sessionToken }
            ?: (shown?.packageName ?: prefs.getString(KEY_APP, null)).let { app -> all.find { it.controller.packageName == app } }
        val session = chosenSession(all, last, { states[it].plays }, { states[it].loads }, { it.title != null })
        val plays = states[session].plays
        // An app that plays always has the card, so the car is not asked then. One that only loads may do so for ever, without a network.
        val (source, art) = (if (plays) null else readCar()) ?: (null to null)
        val before = place ?: CarPlace(prefs.getBoolean(KEY_CAR, true))
        val at = before.next(session != null, plays, source?.source, source?.status).also { place = it }
        if (at.kept != before.kept) prefs.edit { putBoolean(KEY_CAR, at.kept) }
        if (session != null) shown = session.controller
        target = if (at.shown) source else session?.controller
        val track = if (at.shown) track(source!!, art) else session?.track(states[session])
        track?.app?.let { if (it != prefs.getString(KEY_APP, null)) prefs.edit { putString(KEY_APP, it) } }
        // It is still connecting right after the start.
        val silent = stuck || car?.connected != true && now() - startedAt > CONNECT_MS
        return MediaState(track, prefs.getString(KEY_APP, null), silent)
    }

    /** Without the notification access there is none to see. */
    private fun activeSessions(): List<Session> {
        val active = try {
            if (!listening) {
                sessions.addOnActiveSessionsChangedListener(changed, listener, main)
                listening = true
            }
            sessions.getActiveSessions(listener)
        } catch (_: SecurityException) {
            release()
            emptyList()
        }
        val tokens = active.map { it.sessionToken }
        (known.keys - tokens.toSet()).forEach { known.remove(it)?.let { gone -> gone.controller.unregisterCallback(gone) } }
        return active.map { known.getOrPut(it.sessionToken) { Session(it) } }
    }

    private fun release() {
        if (listening) sessions.removeOnActiveSessionsChangedListener(changed)
        listening = false
        known.values.forEach { it.controller.unregisterCallback(it) }
        known.clear()
    }

    /** The car's source with its cover, which may come from another app's provider: neither call can be cut short, only given up. */
    private suspend fun readCar(): Pair<CarMediaState, ImageBitmap?>? {
        val car = car ?: return null
        val read = reading ?: scope.async(Dispatchers.IO) { car.read()?.let { it to cover(it.track) } }.also { reading = it }
        // Null is an answer too, "no source": what counts is that it ended.
        val ended = withTimeoutOrNull(if (stuck) 0 else READ_TIMEOUT_MS) { read.join() } != null || read.isCompleted
        if (ended != !stuck) Log.w(TAG, if (ended) "the car's media answers again" else "the car's media does not answer")
        stuck = !ended
        if (!ended) return null
        reading = null
        return read.await()
    }

    /** Encoded bytes from a phone's projection, a content URI from USB and Bluetooth. Decoded only when it changes. */
    private fun cover(track: CarMediaTrack?): ImageBitmap? {
        val bytes = track?.artBytes?.takeIf { it.isNotEmpty() }
        val key: Any = bytes?.contentHashCode() ?: track?.artUrl ?: return null
        carArt?.let { (last, art) -> if (last == key) return art }
        val art = if (bytes != null) decode { bytes.inputStream() } else fromUri(track?.artUrl.orEmpty())
        carArt = key to art
        return art
    }

    private fun track(source: CarMediaState, art: ImageBitmap?): Track {
        val name = context.getString(source.source.label)
        val duration = source.durationMs.toLong().takeIf { it > 0 }
        return Track(
            // The radio gives no text: it still says what it is.
            name, source.source.app, source.track?.title?.ifBlank { null } ?: name, source.track?.artist?.ifBlank { null }, art,
            source.status == CarPlayStatus.PLAYING, source.positionMs.toLong().takeIf { duration != null }, now(), 1f, duration,
            // As the car's own card: no command while the source gives no status, as the radio never does.
            if (source.status == null) emptySet() else MediaCommand.entries.toSet(),
        )
    }

    private val names = HashMap<String, String>()

    private fun nameOf(app: String) = names.getOrPut(app) {
        val pm = context.packageManager
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString() }.getOrDefault(app)
    }

    private fun fromUri(uri: String): ImageBitmap? =
        if (!uri.startsWith("content://")) null else decode { context.contentResolver.openInputStream(uri.toUri()) }

    private fun decode(open: () -> InputStream?): ImageBitmap? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(size.outWidth, size.outHeight, ART_PX) }
        open()?.use { BitmapFactory.decodeStream(it, null, options) }?.bounded()
    } catch (e: IOException) {
        null.also { Log.w(TAG, "cover", e) }
    } catch (e: RuntimeException) {
        // Another app's provider: anything can be wrong with it.
        null.also { Log.w(TAG, "cover", e) }
    }

    private fun Bitmap.bounded(): ImageBitmap {
        val by = ART_PX / maxOf(width, height).toFloat()
        return (if (by >= 1) this else scale((width * by).toInt().coerceAtLeast(1), (height * by).toInt().coerceAtLeast(1))).asImageBitmap()
    }

    private fun MediaMetadata?.text(vararg keys: String) = keys.firstNotNullOfOrNull { this?.getString(it)?.ifBlank { null } }

    private val PlaybackState?.plays get() = this?.state == PlaybackState.STATE_PLAYING
    private val PlaybackState?.loads get() = this?.state == PlaybackState.STATE_BUFFERING

    /** An app that declares nothing may still take them all. */
    private fun takes(actions: Long): Set<MediaCommand> = MediaCommand.entries.filterTo(HashSet()) {
        val any = when (it) {
            MediaCommand.PLAY -> PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE
            MediaCommand.PAUSE -> PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE
            MediaCommand.PREVIOUS -> PlaybackState.ACTION_SKIP_TO_PREVIOUS
            MediaCommand.NEXT -> PlaybackState.ACTION_SKIP_TO_NEXT
        }
        actions == 0L || actions and any != 0L
    }

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val TAG = "DeckMedia"
        const val KEY_CAR = "car"
        const val KEY_APP = "app"
        const val ART_PX = 512
        const val POLL_MS = 2_000L
        /** Over a change of layout. */
        const val KEEP_MS = 1_000L
        const val READ_TIMEOUT_MS = 3_000L
        const val COVER_MS = 500L
        const val CONNECT_MS = 10_000L
        /** The car's source takes a moment to say what a command did. */
        const val SETTLE_MS = 400L
        val ART_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        )
        val ART_URI_KEYS = listOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )
    }
}
