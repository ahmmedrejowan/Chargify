package com.rejowan.chargify.domain.util

import kotlin.math.roundToInt

/** Turns the raw values Android reports into the numbers the app shows. */
object BatteryReadings {

    /** Percentage from a level and its scale, or null if the scale is unusable. */
    fun chargePercent(level: Int, scale: Int): Int? =
        if (scale > 0 && level >= 0) level * 100 / scale else null

    /** Volts, to two places, from millivolts. */
    fun volts(millivolts: Int): Float = (millivolts / 10.0f).roundToInt() / 100.0f
}
