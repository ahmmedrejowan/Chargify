package com.rejowan.chargify.data.repository

import android.content.SharedPreferences
import com.rejowan.chargify.data.local.ChargingSession
import kotlin.math.abs

/**
 * The one place that turns plugging and unplugging into sessions. The power receiver and
 * the open app both report what they see; a change is only a change once, so it is saved
 * once. The session under way is kept in [prefs].
 */
class ChargingSessionRecorder(
    private val prefs: SharedPreferences,
    private val repository: ChargingHistoryRepository,
    private val now: () -> Long = System::currentTimeMillis
) {

    /** The finished session, if this is a change from the one under way. Save it with [save]. */
    @Synchronized
    fun onPowerState(
        isCharging: Boolean,
        level: Int,
        temperature: Float,
        powerSource: String
    ): ChargingSession? {
        val startTime = prefs.getLong(KEY_START_TIME, 0L)
        if (startTime > 0 && prefs.getBoolean(KEY_IS_CHARGING, false) == isCharging) return null

        val startLevel = prefs.getInt(KEY_START_LEVEL, -1)
        val samples = prefs.getInt(KEY_SAMPLE_COUNT, 0)
        val currents = prefs.getInt(KEY_CURRENT_COUNT, 0)
        val time = now()
        val finished = if (startTime > 0 && startLevel >= 0 &&
            time - startTime > 60_000 && level != startLevel
        ) {
            ChargingSession(
                startTime = startTime,
                endTime = time,
                startLevel = startLevel,
                endLevel = level,
                isCharging = !isCharging,
                powerSource = prefs.getString(KEY_POWER_SOURCE, null) ?: "Battery",
                averageCurrentMa =
                    if (currents > 0) prefs.getFloat(KEY_CURRENT_TOTAL, 0f) / currents else 0f,
                averageTempCelsius =
                    if (samples > 0) prefs.getFloat(KEY_TEMP_TOTAL, 0f) / samples else temperature
            )
        } else {
            null
        }
        startOver(isCharging, level, powerSource)
        return finished
    }

    /**
     * For the first look at the battery after a start. A change nobody saw cannot be
     * timed, so a session that no longer fits is dropped rather than saved.
     */
    @Synchronized
    fun resume(isCharging: Boolean, level: Int, powerSource: String) {
        val startLevel = prefs.getInt(KEY_START_LEVEL, -1)
        val fits = prefs.getLong(KEY_START_TIME, 0L) > 0 &&
            prefs.getBoolean(KEY_IS_CHARGING, false) == isCharging &&
            // A weak charger can lose a little while plugged in, and a reading can bounce.
            if (isCharging) level >= startLevel - LEVEL_SLACK else level <= startLevel + LEVEL_SLACK
        if (!fits) startOver(isCharging, level, powerSource)
    }

    /** Begins a session, forgetting the one under way. */
    @Synchronized
    fun startOver(isCharging: Boolean, level: Int, powerSource: String) {
        prefs.edit()
            .putLong(KEY_START_TIME, now())
            .putInt(KEY_START_LEVEL, level)
            .putBoolean(KEY_IS_CHARGING, isCharging)
            .putString(KEY_POWER_SOURCE, powerSource)
            .putFloat(KEY_CURRENT_TOTAL, 0f)
            .putFloat(KEY_TEMP_TOTAL, 0f)
            .putInt(KEY_SAMPLE_COUNT, 0)
            .putInt(KEY_CURRENT_COUNT, 0)
            .apply()
    }

    @Synchronized
    fun addSample(currentMa: Float?, temperature: Float) {
        val edit = prefs.edit()
        if (currentMa != null) {
            edit.putFloat(KEY_CURRENT_TOTAL, prefs.getFloat(KEY_CURRENT_TOTAL, 0f) + abs(currentMa))
                .putInt(KEY_CURRENT_COUNT, prefs.getInt(KEY_CURRENT_COUNT, 0) + 1)
        }
        edit
            .putFloat(KEY_TEMP_TOTAL, prefs.getFloat(KEY_TEMP_TOTAL, 0f) + temperature)
            .putInt(KEY_SAMPLE_COUNT, prefs.getInt(KEY_SAMPLE_COUNT, 0) + 1)
            .apply()
    }

    suspend fun save(session: ChargingSession) = repository.addSession(session)

    companion object {
        const val PREFS_NAME = "charging_session_prefs"
        private const val LEVEL_SLACK = 5
        private const val KEY_START_TIME = "session_start_time"
        private const val KEY_START_LEVEL = "session_start_level"
        private const val KEY_IS_CHARGING = "session_is_charging"
        private const val KEY_POWER_SOURCE = "session_power_source"
        private const val KEY_CURRENT_TOTAL = "current_samples"
        private const val KEY_TEMP_TOTAL = "temp_samples"
        private const val KEY_SAMPLE_COUNT = "sample_count"
        private const val KEY_CURRENT_COUNT = "current_count"
    }
}
