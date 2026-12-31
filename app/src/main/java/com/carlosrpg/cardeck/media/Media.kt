package com.carlosrpg.cardeck.media

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import app.jconfig.carbus.media.CarMediaSource
import app.jconfig.carbus.media.CarPlayStatus
import com.carlosrpg.cardeck.R

/** What a card can ask of the player. */
enum class MediaCommand { PLAY, PAUSE, PREVIOUS, NEXT }

/** What is playing, or was a moment ago. Null: the player does not say. */
data class Track(
    /** The app's name, or the car's source: Bluetooth, USB... */
    val source: String,
    /** The app that shows it. It may not be one that can be opened. */
    val app: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val art: ImageBitmap? = null,
    val playing: Boolean = false,
    /** Where it was at [at], on the clock that counts since the start of the system. */
    val positionMs: Long? = null,
    val at: Long = 0,
    val speed: Float = 1f,
    /** None for a live stream or the radio. */
    val durationMs: Long? = null,
    /** What the player takes now. */
    val takes: Set<MediaCommand> = MediaCommand.entries.toSet(),
)

/** [lastApp]: to start from when nothing plays. [carSilent]: the car's own sources cannot be known, only the apps of the screen. */
data class MediaState(val track: Track? = null, val lastApp: String? = null, val carSilent: Boolean = false)

/** The players tell where they are only when something changes. */
internal fun Track.positionAt(now: Long): Long? = positionMs?.let {
    val moved = if (playing) ((now - at).coerceAtLeast(0) * speed).toLong() else 0
    (it + moved).coerceIn(0, durationMs ?: Long.MAX_VALUE)
}

/**
 * The session to show: one that plays, in the system's order, which has the latest first; else one that is about to; else the one already
 * on the screen, so that a pause does not bring up another app; else any. One that neither plays nor has a title has nothing to show.
 */
internal fun <T> chosenSession(all: List<T>, shown: T?, plays: (T) -> Boolean, loads: (T) -> Boolean, titled: (T) -> Boolean): T? {
    val real = all.filter { plays(it) || loads(it) || titled(it) }
    return real.firstOrNull(plays) ?: real.firstOrNull(loads) ?: shown?.takeIf { it in real } ?: real.firstOrNull()
}

/**
 * Whether the card shows the car's own source and not an app. Whichever plays wins, an app first. When neither does, the one on the
 * screen stays: pausing an app must not hand the card to a source that happens to exist, nor the other way round.
 */
internal fun showsCar(app: Boolean, appPlays: Boolean, car: Boolean, carStatus: CarPlayStatus?, carShown: Boolean): Boolean = when {
    !car || appPlays -> false
    carStatus == CarPlayStatus.PLAYING || carStatus == CarPlayStatus.LOADING -> true
    else -> !app || carShown
}

/**
 * Whether the car's own source has the card, and not an app. [shown]: now. [kept]: who gets it back when neither plays, also after a
 * restart. [source]: the last one that the car named.
 */
internal data class CarPlace(val shown: Boolean, val kept: Boolean = shown, val source: CarMediaSource? = null)

/**
 * Null [car]: it has none, or could not be asked. That may last a moment, so it takes the place from nobody: only an app that plays does,
 * and the source is compared with the one before the gap. Another source is the driver's choice, and may be the radio, which never says
 * that it plays.
 */
internal fun CarPlace.next(app: Boolean, appPlays: Boolean, car: CarMediaSource?, status: CarPlayStatus?): CarPlace {
    val changed = car != null && source != null && car != source
    val shows = showsCar(app, appPlays, car != null, status, kept || changed)
    return CarPlace(shows, if (shows || appPlays) shows else kept, car ?: source)
}

/** How much smaller a picture is decoded: the power of two that leaves its larger side at [limit] or just above. */
internal fun sampleSize(width: Int, height: Int, limit: Int): Int {
    var by = 1
    while (maxOf(width, height) / (by * 2) >= limit) by *= 2
    return by
}

/** The app of the head unit that shows a source of the car. DAB and the online sources have none here. */
internal val CarMediaSource.app: String?
    get() = when (this) {
        CarMediaSource.ANDROID_AUTO -> "com.google.android.projection.sink"
        CarMediaSource.CARPLAY -> "com.desaysv.vehicle.carplayapp"
        CarMediaSource.BLUETOOTH, CarMediaSource.LOCAL, CarMediaSource.RADIO -> "com.desaysv.svaudioapp"
        CarMediaSource.VIDEO -> "com.desaysv.videoapp"
        else -> null
    }

@get:StringRes
internal val CarMediaSource.label: Int
    get() = when (this) {
        CarMediaSource.LOCAL -> R.string.source_usb
        CarMediaSource.BLUETOOTH -> R.string.source_bluetooth
        CarMediaSource.CARPLAY -> R.string.quick_carplay
        CarMediaSource.ANDROID_AUTO -> R.string.quick_android_auto
        CarMediaSource.HICAR -> R.string.source_hicar
        CarMediaSource.CARLIFE -> R.string.source_carlife
        CarMediaSource.ONLINE -> R.string.source_online
        CarMediaSource.VIDEO -> R.string.source_video
        CarMediaSource.RADIO -> R.string.source_radio
        CarMediaSource.DAB -> R.string.source_dab
    }
