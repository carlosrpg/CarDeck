package com.carlosrpg.cardeck.media

import app.jconfig.carbus.media.CarPlayStatus
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class MediaTest {
    private data class Session(val name: String, val plays: Boolean = false, val titled: Boolean = true)

    private fun chosen(shown: Session?, vararg all: Session) = chosenSession(all.toList(), shown, { it.plays }, { it.titled })

    @Test
    fun `the app that plays wins, then the one on the screen`() {
        val a = Session("a")
        val b = Session("b")
        val playing = Session("c", plays = true)
        assertThat(chosen(a, a, playing)).isEqualTo(playing)
        assertThat(chosen(b, a, b)).isEqualTo(b)
        assertThat(chosen(null, a, b)).isEqualTo(a)
        // The one on the screen is gone.
        assertThat(chosen(b, a)).isEqualTo(a)
        assertThat(chosen(null)).isNull()
    }

    @Test
    fun `a session without a title counts only while it plays`() {
        val empty = Session("empty", titled = false)
        assertThat(chosen(empty, empty)).isNull()
        assertThat(chosen(null, empty, Session("a"))).isEqualTo(Session("a"))
        assertThat(chosen(null, empty.copy(plays = true))).isEqualTo(empty.copy(plays = true))
    }

    @Test
    fun `an app that plays has the card, and the car's source only while no app does`() {
        val playing = CarPlayStatus.PLAYING
        assertThat(showsCar(app = true, appPlays = true, car = true, playing, carShown = true)).isFalse()
        assertThat(showsCar(app = true, appPlays = false, car = true, playing, carShown = false)).isTrue()
        assertThat(showsCar(app = true, appPlays = false, car = true, CarPlayStatus.LOADING, carShown = false)).isTrue()
        assertThat(showsCar(app = false, appPlays = false, car = false, null, carShown = true)).isFalse()
    }

    @Test
    fun `a pause does not hand the card over`() {
        val paused = CarPlayStatus.PAUSED
        assertThat(showsCar(app = true, appPlays = false, car = true, paused, carShown = false)).isFalse()
        assertThat(showsCar(app = true, appPlays = false, car = true, paused, carShown = true)).isTrue()
        assertThat(showsCar(app = false, appPlays = false, car = true, paused, carShown = false)).isTrue()
    }

    @Test
    fun `the position moves only while it plays, and never past the end`() {
        val track = Track("app", positionMs = 10_000, at = 1_000, playing = true, durationMs = 15_000)
        assertThat(track.positionAt(3_000)).isEqualTo(12_000)
        assertThat(track.copy(speed = 2f).positionAt(3_000)).isEqualTo(14_000)
        assertThat(track.positionAt(60_000)).isEqualTo(15_000)
        assertThat(track.copy(playing = false).positionAt(60_000)).isEqualTo(10_000)
        assertThat(track.copy(positionMs = null).positionAt(3_000)).isNull()
    }

    @Test
    fun `a large cover is decoded smaller, but not below the limit`() {
        assertThat(sampleSize(300, 300, 512)).isEqualTo(1)
        assertThat(sampleSize(1_000, 1_000, 512)).isEqualTo(1)
        assertThat(sampleSize(1_024, 600, 512)).isEqualTo(2)
        assertThat(sampleSize(4_000, 3_000, 512)).isEqualTo(4)
        // What could not be read.
        assertThat(sampleSize(-1, -1, 512)).isEqualTo(1)
    }
}
