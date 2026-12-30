package com.carlosrpg.cardeck.window

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CameraTest {
    /** What the car's service sends when it has no value. */
    private val none = 100

    private fun CameraState.video(by: (RvcSignal) -> RvcSignal) = copy(video = by(video))
    private fun CameraState.reversing(by: (RvcSignal) -> RvcSignal) = copy(reversing = by(reversing))
    private fun both(video: Int?, reversing: Int?, now: Long = 0) =
        CameraState(connected = true).video { it.read(video, it.changes, now) }.reversing { it.read(reversing, it.changes, now) }

    @Test
    fun `status codes`() {
        assertThat(CameraState().camera(0)).isEqualTo(Camera.NOT_CONNECTED)
        assertThat(both(1, 1).camera(0)).isEqualTo(Camera.OFF)
        assertThat(both(2, 1).camera(0)).isEqualTo(Camera.ON)
        assertThat(both(null, 2).camera(0)).isEqualTo(Camera.ON)
    }

    @Test
    fun `no value from the start is not silence`() {
        for (code in listOf(none, 99, 0)) assertThat(both(code, code).camera(0)).isEqualTo(Camera.NOT_REPORTED)
        assertThat(both(1, none).camera(0)).isEqualTo(Camera.NOT_REPORTED)
    }

    @Test
    fun `no value never changes a known one, and counts as an answer`() {
        for ((code, camera) in listOf(1 to Camera.OFF, 2 to Camera.ON)) {
            val later = CameraState.SILENT_MS * 3
            val state = both(code, 1).video { it.read(none, it.changes, later) }.reversing { it.read(none, it.changes, later) }
            assertThat(state.camera(later)).isEqualTo(camera)
        }
    }

    @Test
    fun `one signal that stops answering is silence, whatever the other does`() {
        val later = CameraState.SILENT_MS
        val state = both(1, 1).video { it.read(1, it.changes, later) }.reversing { it.read(null, it.changes, later) }
        assertThat(state.camera(later - 1)).isEqualTo(Camera.OFF)
        assertThat(state.camera(later)).isEqualTo(Camera.SILENT)
        assertThat(both(1, null).camera(0)).isEqualTo(Camera.SILENT)
    }

    @Test
    fun `a read asked for before a push does not undo it`() {
        val asked = both(1, 1).video.changes
        val pushed = both(1, 1).video { it.pushed(2, 10) }
        assertThat(pushed.video { it.read(1, asked, 20) }.camera(20)).isEqualTo(Camera.ON)
        assertThat(pushed.video { it.read(1, it.changes, 20) }.camera(20)).isEqualTo(Camera.OFF)
    }

    @Test
    fun `a camera lost while on stays so until both sides are back with a value, or the gear is in P`() {
        val lost = both(2, 1).disconnected()
        assertThat(lost.camera(0)).isEqualTo(Camera.LOST)
        assertThat(lost.disconnected().camera(0)).isEqualTo(Camera.LOST)
        val back = lost.copy(connected = true).reversing { it.read(1, it.changes, 0) }
        assertThat(back.camera(0)).isEqualTo(Camera.LOST)
        assertThat(back.video { it.read(none, it.changes, 0) }.camera(0)).isEqualTo(Camera.LOST)
        assertThat(back.disconnected().camera(0)).isEqualTo(Camera.LOST)
        assertThat(back.video { it.read(1, it.changes, 0) }.camera(0)).isEqualTo(Camera.OFF)
        assertThat(lost.parked().camera(0)).isEqualTo(Camera.NOT_CONNECTED)
    }

    @Test
    fun `a camera lost while off leaves only the gear`() {
        assertThat(both(1, 1).disconnected().camera(0)).isEqualTo(Camera.NOT_CONNECTED)
    }

    @Test
    fun `an answer that was on its way when the connection went is not used`() {
        val state = both(1, 1)
        val gone = state.disconnected().video { it.read(1, state.video.changes, 5) }
        assertThat(gone.video.value).isNull()
    }

    @Test
    fun `reads as slow as the car's service can be are not silence`() {
        // A round every 10 s after the one before, each read taking 5 s.
        var state = both(none, none, now = 0)
        for (round in 0L until 5) {
            val start = round * 20_000 + 10_000
            assertThat(state.camera(start + 4_999)).isEqualTo(Camera.NOT_REPORTED)
            state = state.video { it.read(none, it.changes, start + 5_000) }
            assertThat(state.camera(start + 9_999)).isEqualTo(Camera.NOT_REPORTED)
            state = state.reversing { it.read(none, it.changes, start + 10_000) }
        }
    }
}
