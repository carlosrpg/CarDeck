package com.carlosrpg.cardeck.update

import java.io.File
import java.security.MessageDigest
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
private const val MAX_BYTES = 200L * 1024 * 1024
private val SHA256 = Regex("[0-9a-f]{64}")
