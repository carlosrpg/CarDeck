package com.carlosrpg.cardeck.media

import app.jconfig.carbus.media.CarMediaSource
import app.jconfig.carbus.media.CarMediaSource.BLUETOOTH
import app.jconfig.carbus.media.CarMediaSource.RADIO
import app.jconfig.carbus.media.CarPlayStatus
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class MediaTest {
    private data class Session(val name: String, val plays: Boolean = false, val titled: Boolean = true, val loads: Boolean = false)

    private fun chosen(shown: Session?, vararg all: Session) = chosenSession(all.toList(), shown, { it.plays }, { it.loads }, { it.titled })

    @Test
    fun `the app that plays wins, then the one on the screen`() {
        val a = Session("a")
        val b = Session("b")
        val playing = Session("c", plays = true)
        assertThat(chosen(a, a, playing)).isEqualTo(playing)
        assertThat(chosen(b, a, b)).isEqualTo(b)
        assertThat(chosen(null, a, b)).isEqualTo(a)
        // One that waits for the network comes after one that plays.
        val loading = Session("d", loads = true)
        assertThat(chosen(a, loading, playing)).isEqualTo(playing)
        assertThat(chosen(a, a, loading)).isEqualTo(loading)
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

    private fun CarPlace.idle(car: CarMediaSource?, status: CarPlayStatus? = CarPlayStatus.PAUSED) = next(app = true, appPlays = false, car, status)

    @Test
    fun `a source that is not known for a moment does not lose the card`() {
        val car = CarPlace(true).idle(BLUETOOTH)
        assertThat(car.shown).isTrue()
        val unknown = car.idle(null, null)
        assertThat(unknown.shown).isFalse()
        assertThat(unknown.idle(BLUETOOTH).shown).isTrue()
        // The same after a restart, which remembers only who had it.
        assertThat(CarPlace(unknown.kept).idle(null, null).idle(BLUETOOTH).shown).isTrue()
    }

    @Test
    fun `an app that played keeps the card through the same gap`() {
        val app = CarPlace(true).idle(BLUETOOTH).next(app = true, appPlays = true, null, null)
        assertThat(app.kept).isFalse()
        assertThat(app.idle(BLUETOOTH).shown).isFalse()
        assertThat(app.idle(BLUETOOTH).idle(null, null).idle(BLUETOOTH).shown).isFalse()
        assertThat(app.next(app = false, appPlays = false, BLUETOOTH, CarPlayStatus.PAUSED).shown).isTrue()
    }

    @Test
    fun `another source of the car takes the card from an app that does not play`() {
        val app = CarPlace(true).idle(BLUETOOTH).next(app = true, appPlays = true, null, null).idle(BLUETOOTH)
        // The radio gives no status.
        val radio = app.idle(RADIO, null)
        assertThat(radio.shown).isTrue()
        assertThat(radio.idle(RADIO, null).shown).isTrue()
        assertThat(app.idle(null, null).idle(RADIO, null).shown).isTrue()
        // Not after a start: nothing is known of the time before.
        assertThat(CarPlace(false).idle(null, null).idle(RADIO, null).shown).isFalse()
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
