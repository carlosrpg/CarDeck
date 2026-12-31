package com.carlosrpg.cardeck.cards

import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.ClimateSwitch
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.theme.NONE
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal fun Any?.orNone() = this?.toString() ?: NONE

/** 1.0 is the top of [range]; null stays null, so that the scale is drawn empty. */
internal fun shareOf(value: Int?, range: IntRange) = value?.let { (it - range.first) / (range.last - range.first).toFloat() }

/** The value of [range] at this share of a slider. */
internal fun valueAt(share: Float, range: IntRange) = (range.first + share * (range.last - range.first)).roundToInt()

/** Null when the car told neither, or not the one of a battery or a tank that is not empty: the other alone would pass for the whole. */
internal fun totalRange(electricKm: Int?, fuelKm: Int?, batteryPercent: Int?, fuelPercent: Int?): Int? {
    fun unread(km: Int?, percent: Int?) = km == null && percent != null && percent > 0
    if (unread(electricKm, batteryPercent) || unread(fuelKm, fuelPercent)) return null
    return listOfNotNull(electricKm, fuelKm).takeIf { it.isNotEmpty() }?.sum()
}

private const val KPA_PER_PSI = 6.894757

internal fun psi(kpa: Double?) = kpa?.let { (it / KPA_PER_PSI).roundToInt() }

internal fun oneDecimal(value: Double?, locale: Locale) = value?.let { "%.1f".format(locale, it) } ?: NONE

/**
 * The hold target can be set only when the car itself says that it is in Forced: [state] also has what was asked and not answered yet.
 */
internal fun canHold(state: CarState, raw: Map<Item, List<Int>>) = state.holdTarget != null && state.batteryMode == BatteryMode.FORCED &&
    raw[Item.BATTERY_MODE]?.firstOrNull()?.let(BatteryMode::fromStatus) == BatteryMode.FORCED

/** Whether the climate is on by the car's own word: [state] also has what was asked and not answered yet. */
internal fun climateReads(state: CarState, raw: Map<Item, List<Int>>): Boolean? =
    if (state.climateOn == null) null else ClimateSwitch.POWER.isOn(raw[Item.CLIMATE]?.firstOrNull())

/** The apps that the user chose and are installed, in that order; with none, the first installed. */
internal fun <T> favouriteApps(all: List<T>, chosen: List<String>, packageName: (T) -> String): List<T> {
    val byPackage = all.associateBy(packageName)
    return chosen.mapNotNull(byPackage::get).ifEmpty { all }
}

fun timeText(at: LocalDateTime, is24: Boolean, locale: Locale): String =
    DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", locale).format(at)

/** With a capital, and without the points that some languages put after a short name. */
fun dateText(at: LocalDateTime, pattern: String, locale: Locale): String =
    DateTimeFormatter.ofPattern(pattern, locale).format(at).replace(".", "").replaceFirstChar { it.titlecase(locale) }

/** For something in a list: the time when it is of today, otherwise the day. */
internal fun whenText(at: LocalDateTime, now: LocalDateTime, is24: Boolean, yesterday: String, locale: Locale): String = when {
    at.toLocalDate() == now.toLocalDate() -> timeText(at, is24, locale)
    at.toLocalDate() == now.toLocalDate().minusDays(1) -> yesterday
    else -> dateText(at, "d MMM", locale)
}

/** Of a trip: 38 min, or 1 h 05. */
internal fun spanText(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "$minutes min" else "%d h %02d".format(Locale.ROOT, minutes / 60, minutes % 60)
}

/** 1:05, and with the hours when there are any. */
internal fun lengthText(ms: Long): String {
    val s = ms / 1_000
    return if (s < 3_600) "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
    else "%d:%02d:%02d".format(Locale.ROOT, s / 3_600, s / 60 % 60, s % 60)
}
