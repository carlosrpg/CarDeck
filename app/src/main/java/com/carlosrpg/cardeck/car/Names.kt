package com.carlosrpg.cardeck.car

import androidx.annotation.StringRes
import app.jconfig.carbus.carinfo.BatteryMode
import app.jconfig.carbus.carinfo.CabinTempSpec
import app.jconfig.carbus.carinfo.FcwLevel
import app.jconfig.carbus.carinfo.RegenLevel
import com.carlosrpg.cardeck.R

/** One step outside the range that can be set is what the car's panel shows as LO and HI. */
fun temperatureText(celsius: Int) = when {
    celsius < CabinTempSpec.MIN -> "LO"
    celsius > CabinTempSpec.MAX -> "HI"
    else -> "$celsius °C"
}

/** The same with only a small sign: beside the buttons that change it. */
fun degrees(celsius: Int) = temperatureText(celsius).replace(" °C", "°")

@get:StringRes
val BatteryMode.label
    get() = when (this) {
        BatteryMode.INITIAL -> R.string.battery_initial
        BatteryMode.SMART -> R.string.battery_smart
        BatteryMode.FORCED -> R.string.battery_forced
    }

@get:StringRes
val RegenLevel.label
    get() = when (this) {
        RegenLevel.LOW -> R.string.regen_low
        RegenLevel.MEDIUM -> R.string.regen_medium
        RegenLevel.HIGH -> R.string.regen_high
    }

@get:StringRes
val FcwLevel.label
    get() = when (this) {
        FcwLevel.OFF -> R.string.inactive
        FcwLevel.NEAR -> R.string.warning_near
        FcwLevel.STANDARD -> R.string.warning_standard
        FcwLevel.FAR -> R.string.warning_far
    }
