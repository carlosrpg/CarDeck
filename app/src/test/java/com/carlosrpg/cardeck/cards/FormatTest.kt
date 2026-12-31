package com.carlosrpg.cardeck.cards

import app.jconfig.carbus.carinfo.BatteryMode
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.HOLD_RANGE
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.car.TEMP_RANGE
import com.carlosrpg.cardeck.car.degrees
import com.carlosrpg.cardeck.theme.NONE
import com.carlosrpg.cardeck.weather.Forecast
import com.carlosrpg.cardeck.weather.Sky
import com.carlosrpg.cardeck.weather.WeatherProblem
import com.carlosrpg.cardeck.weather.WeatherState
import com.google.common.truth.Truth.assertThat
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class FormatTest {
    private val brazil = Locale("pt", "BR")

    @Test
    fun `no value is a dash and an empty scale, never a zero`() {
        assertThat(null.orNone()).isEqualTo(NONE)
        assertThat(0.orNone()).isEqualTo("0")
        assertThat(shareOf(null, TEMP_RANGE)).isNull()
        assertThat(psi(null).orNone()).isEqualTo(NONE)
        assertThat(oneDecimal(null, Locale.US)).isEqualTo(NONE)
        assertThat(totalRange(null, null, null, null)).isNull()
    }

    @Test
    fun `something in a list says the time of today, then yesterday, then the day`() {
        val now = LocalDateTime.of(2026, 1, 1, 0, 5)
        fun text(at: LocalDateTime) = whenText(at, now, true, "Ontem", brazil)
        assertThat(text(now)).isEqualTo("00:05")
        assertThat(text(now.minusMinutes(10))).isEqualTo("Ontem")
        assertThat(text(now.minusDays(2))).isEqualTo("30 dez")
    }

    @Test
    fun `a forecast is old after three quarters of an hour`() {
        val forecast = Forecast(23, Sky.CLEAR, true, emptyList(), at = 0)
        assertThat(forecast.isOld(45 * 60_000L)).isFalse()
        assertThat(forecast.isOld(45 * 60_000L + 1)).isTrue()
    }

    @Test
    fun `a refresh that brings no new forecast has failed`() = runBlocking<Unit> {
        val old = WeatherState(Forecast(23, Sky.CLEAR, true, emptyList(), at = 0))
        val weather = MutableStateFlow(old)
        assertThat(refreshed(weather, 60_000) { weather.value = old.copy(problem = WeatherProblem.OFFLINE, triedAt = 1) }).isFalse()
        // The same problem again.
        assertThat(refreshed(weather, 60_000) { weather.value = weather.value.copy(triedAt = 2) }).isFalse()
        assertThat(refreshed(weather, 1) { }).isFalse()
        assertThat(refreshed(weather, 60_000) { weather.value = WeatherState(old.forecast!!.copy(at = 1), triedAt = 3) }).isTrue()
    }

    @Test
    fun `a trip's length has hours only when there are any`() {
        assertThat(spanText(38 * 60_000L)).isEqualTo("38 min")
        assertThat(spanText(65 * 60_000L)).isEqualTo("1 h 05")
    }

    @Test
    fun `the range is the sum of what the car tells`() {
        assertThat(totalRange(58, 554, 61, 72)).isEqualTo(612)
        assertThat(totalRange(0, 554, 0, 72)).isEqualTo(554)
        // An empty tank has no range. One that is not empty has one, which was not read.
        assertThat(totalRange(58, null, 61, 0)).isEqualTo(58)
        assertThat(totalRange(58, null, 61, null)).isEqualTo(58)
        assertThat(totalRange(58, null, 61, 45)).isNull()
        assertThat(totalRange(null, 554, 61, 72)).isNull()
    }

    @Test
    fun `every step of a slider comes back as itself`() {
        for (percent in HOLD_RANGE) assertThat(valueAt(shareOf(percent, HOLD_RANGE)!!, HOLD_RANGE)).isEqualTo(percent)
        assertThat(valueAt(0f, HOLD_RANGE)).isEqualTo(HOLD_RANGE.first)
        assertThat(valueAt(1f, HOLD_RANGE)).isEqualTo(HOLD_RANGE.last)
    }

    @Test
    fun `the ends of the temperature are words`() {
        assertThat(listOf(15, 16, 30, 31).map(::degrees)).containsExactly("LO", "16°", "30°", "HI").inOrder()
    }

    @Test
    fun `the hold target waits until the car itself says Forced`() {
        val asked = CarState(batteryMode = BatteryMode.FORCED, holdTarget = 50)
        fun read(status: Int?) = status?.let { mapOf(Item.BATTERY_MODE to listOf(it)) }.orEmpty()
        assertThat(canHold(asked, read(3))).isTrue()
        assertThat(canHold(asked, read(1))).isFalse()
        assertThat(canHold(asked, read(null))).isFalse()
        // Asked to leave it: at once, before the car answers.
        assertThat(canHold(asked.copy(batteryMode = BatteryMode.SMART), read(3))).isFalse()
        assertThat(canHold(asked.copy(holdTarget = null), read(3))).isFalse()
    }

    @Test
    fun `favourites keep the user's order, without the ones not installed`() {
        val all = listOf("a", "b", "c")
        assertThat(favouriteApps(all, listOf("c", "gone", "a")) { it }).containsExactly("c", "a").inOrder()
        assertThat(favouriteApps(all, emptyList()) { it }).isEqualTo(all)
        assertThat(favouriteApps(all, listOf("gone")) { it }).isEqualTo(all)
    }

    @Test
    fun `numbers and dates follow the language`() {
        val at = LocalDateTime.of(2026, 12, 30, 20, 4)
        assertThat(oneDecimal(16.25, brazil)).isEqualTo("16,3")
        assertThat(oneDecimal(5.4, Locale.US)).isEqualTo("5.4")
        assertThat(psi(248.5)).isEqualTo(36)
        assertThat(timeText(at, true, brazil)).isEqualTo("20:04")
        assertThat(timeText(at, false, Locale.US)).isEqualTo("8:04")
        assertThat(dateText(at, "EEEE", Locale.US)).isEqualTo("Wednesday")
        assertThat(dateText(at, "EEE, d MMM", brazil)).isEqualTo("Qua, 30 dez")
    }

    @Test
    fun `the length of a track`() {
        assertThat(listOf(0L, 65_900, 3_725_000).map(::lengthText)).containsExactly("0:00", "1:05", "1:02:05").inOrder()
    }
}
