package com.carlosrpg.cardeck.window

/** The reversing and surround camera, as VDBus domain `rvc` tells it. */
enum class Camera {
    OFF, ON,

    /** It answers, but has not given a value for one of the two signals yet: only the gear counts. */
    NOT_REPORTED,

    /** Connected, and one of the two signals does not answer. */
    SILENT,

    /** The connection went while the camera was on. */
    LOST,

    /** The domain is not connected: only the gear counts. */
    NOT_CONNECTED,
}

/**
 * One signal of `rvc`. [value] is the last real one, 1 off or 2 on; [last] is the last code of any kind, for the diagnostics.
 * [heardAt] is the time of the last answer of any kind. [changes] goes up with whatever makes a read in progress too old.
 */
data class RvcSignal(
    val value: Int? = null,
    val last: Int? = null,
    val heardAt: Long? = null,
    val changes: Int = 0,
    val lost: Boolean = false,
) {
    fun pushed(status: Int?, now: Long) = if (status == null) this else heard(status, now).copy(changes = changes + 1)

    /** The answer to a read asked for when [changes] was [asked]. Null: no answer, and nothing is learnt. */
    fun read(status: Int?, asked: Int, now: Long) = if (status == null || asked != changes) this else heard(status, now)

    fun disconnected() = RvcSignal(changes = changes + 1, lost = lost || value == ON)

    /** The car's service sends another code (100) when it was given no value: that is an answer, but it says nothing of the camera. */
    private fun heard(status: Int, now: Long) =
        copy(last = status, heardAt = now).let { if (status == OFF || status == ON) it.copy(value = status, lost = false) else it }

    companion object {
        const val OFF = 1
        const val ON = 2
    }
}

/** What is known of the camera. The rules are in docs/ARCHITECTURE.md, "When the deck must get out of the way". */
data class CameraState(val connected: Boolean = false, val video: RvcSignal = RvcSignal(), val reversing: RvcSignal = RvcSignal()) {
    fun disconnected() = if (connected) CameraState(false, video.disconnected(), reversing.disconnected()) else this

    /** In P a camera that was on when the connection went is forgotten. */
    fun parked() = copy(video = video.copy(lost = false), reversing = reversing.copy(lost = false))

    fun camera(now: Long): Camera {
        val both = listOf(video, reversing)
        return when {
            both.any { it.value == RvcSignal.ON } -> Camera.ON
            both.any { it.lost } -> Camera.LOST
            !connected -> Camera.NOT_CONNECTED
            both.any { it.heardAt == null || now - it.heardAt >= SILENT_MS } -> Camera.SILENT
            both.any { it.value == null } -> Camera.NOT_REPORTED
            else -> Camera.OFF
        }
    }

    companion object {
        /** Above the 10 s between two rounds of reads and the 5 s that each of the two may take to answer that it has no value. */
        const val SILENT_MS = 25_000L
    }
}
