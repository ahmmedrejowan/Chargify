package com.rejowan.chargify.domain.util

import kotlin.math.abs
import kotlin.math.roundToInt

/** Turns the raw values Android reports into the numbers the app shows. */
object BatteryReadings {

    /** Percentage from a level and its scale, or null if the scale is unusable. */
    fun chargePercent(level: Int, scale: Int): Int? =
        if (scale > 0 && level >= 0) level * 100 / scale else null

    /** Volts, to two places, from millivolts. */
    fun volts(millivolts: Int): Float = (millivolts / 10.0f).roundToInt() / 100.0f

    /**
     * Milliamps from a BatteryManager current, which most devices give in microamps and
     * some in milliamps. Null when the device has no reading: Int.MIN_VALUE or 0.
     */
    fun milliamps(raw: Int): Float? = when {
        raw == Int.MIN_VALUE || raw == 0 -> null
        abs(raw / 1000) < 1 -> raw.toFloat()
        else -> raw / 1000f
    }

    /** Whether a stored average can be a real current; old records may hold nonsense. */
    fun isPlausibleCurrent(milliamps: Float): Boolean = abs(milliamps) in 1f..MAX_MILLIAMPS

    private const val MAX_MILLIAMPS = 20_000f
}
