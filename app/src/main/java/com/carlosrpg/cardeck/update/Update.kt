package com.carlosrpg.cardeck.update

import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.isMoving
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject

/** A published version, as the release workflow describes it beside the APK (`latest/version.json`). */
data class Update(val version: String, val size: Long, val sha256: String)

/** Null for anything that is not exactly that: the file comes over the network. */
internal fun parseUpdate(body: String): Update? = try {
    val json = JSONObject(body)
    Update(json.getString("version"), json.getLong("size"), json.getString("sha256").lowercase())
        .takeIf { code(it.version) != null && it.size in 1..MAX_BYTES && SHA256.matches(it.sha256) }
} catch (_: JSONException) {
    null
}

/** What a tap on the offer installs: [published], read at the tap, unless it could not be read or is an older one. */
internal fun toInstall(offered: Update, published: Update?) =
    if (published != null && !isNewer(offered.version, published.version)) published else offered

/** Suffixes ("-dev") do not count, as in the APK's versionCode. */
internal fun isNewer(latest: String, current: String): Boolean {
    val published = code(latest) ?: return false
    return published > (code(current) ?: return false)
}

/** The versionCode that the build makes of MAJOR.MINOR.PATCH. */
internal fun code(version: String): Long? {
    val parts = version.substringBefore('-').split('.').map { it.toLongOrNull()?.takeIf { n -> n in 0..999 } ?: return null }
    return if (parts.size == 3) parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2] else null
}

/** Whether to look again: a day after an answer, an hour after a failure. A clock that went back counts as a long time. */
internal fun isDue(now: Long, answered: Long, tried: Long) = now - answered !in 0 until DAY_MS && now - tried !in 0 until HOUR_MS

/** The last download that began by itself: of [version], at [at], and how long to leave it alone after that. */
internal data class Attempt(val version: String, val at: Long, val wait: Long)

/** Whether to download [update] by itself: a broken one is tried again later, a newer one at once. A clock set back counts as long. */
internal fun mayFetch(update: Update, last: Attempt?, now: Long) =
    last == null || last.version != update.version || now - last.at !in 0 until last.wait

/** The last offer on the deck: of [version], on the [day] and in the [start] of the car that it was made. */
internal data class Offered(val version: String, val day: Long, val start: Int)

/** What to offer on the deck, once for each day or start of the car whatever the answer was; null: nothing now. */
internal fun toOffer(state: UpdateState, auto: Boolean, last: Offered?, day: Long, start: Int): Update? {
    if (!auto || state !is UpdateState.Offer || !state.ready) return null
    // After any other problem a tap would only fail again: the settings say why.
    if (state.problem != null && state.problem != UpdateProblem.MOVING) return null
    return state.update.takeIf { Offered(it.version, day, start) != last }
}

/** With [update] found, and its file here or not ([ready]). A download or a question under way goes on. */
internal fun UpdateState.with(update: Update, ready: Boolean): UpdateState = when (this) {
    UpdateState.None -> UpdateState.Offer(update, ready = ready)
    is UpdateState.Offer -> when {
        // What was said about it stays.
        this.update == update -> copy(ready = ready)
        // One that can be installed now is worth more than a newer one that is not here yet.
        this.ready && !ready -> this
        else -> UpdateState.Offer(update, ready = ready)
    }
    is UpdateState.Loading, is UpdateState.Asking -> this
}

/** Whether the car is proven to stand still. Long enough for a reading of its own: the first one may be old. */
internal suspend fun isStopped(drive: Flow<CarState>): Boolean {
    var last = CarState()
    withTimeoutOrNull(READ_MS) { drive.collect { last = it } }
    return !isMoving(last)
}

/** Whether [file] is the published one, byte for byte. */
internal fun Update.matches(file: File): Boolean {
    if (file.length() != size) return false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(BUFFER)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) } == sha256
}

internal const val BUFFER = 64 * 1024
internal const val HOUR_MS = 3_600_000L
internal const val DAY_MS = 24 * HOUR_MS

/** A little over one round of the car's readings. */
private const val READ_MS = 3_000L
private const val MAX_BYTES = 200L * 1024 * 1024
private val SHA256 = Regex("[0-9a-f]{64}")
