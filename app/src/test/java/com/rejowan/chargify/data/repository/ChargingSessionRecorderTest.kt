package com.rejowan.chargify.data.repository

import android.content.SharedPreferences
import com.rejowan.chargify.data.local.ChargingSession
import com.rejowan.chargify.data.local.ChargingSessionDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChargingSessionRecorderTest {

    private var time = 1_000_000L
    private val dao = FakeDao()
    private val recorder = ChargingSessionRecorder(
        MapPreferences(), ChargingHistoryRepository(dao)
    ) { time }

    private fun minutes(count: Int) {
        time += count * 60_000L
    }

    @Test
    fun `a change seen by the receiver and by the app gives one session`() {
        recorder.resume(true, 20, "AC")
        minutes(30)

        val first = recorder.onPowerState(false, 60, 30f, "Battery")
        val unplugged = time
        // The second to notice can be minutes behind.
        minutes(5)
        val second = recorder.onPowerState(false, 58, 30f, "Battery")

        assertEquals(20 to 60, first!!.startLevel to first.endLevel)
        assertEquals(true, first.isCharging)
        assertNull(second)
        minutes(30)
        assertEquals(unplugged, recorder.onPowerState(true, 40, 30f, "AC")!!.startTime)
    }

    @Test
    fun `the session carries the average of the samples taken during it`() {
        recorder.resume(true, 20, "AC")
        recorder.addSample(1000f, 30f)
        recorder.addSample(-2000f, 34f)
        minutes(30)

        val session = recorder.onPowerState(false, 60, 30f, "Battery")!!

        assertEquals(1500f, session.averageCurrentMa, 0.01f)
        assertEquals(32f, session.averageTempCelsius, 0.01f)
    }

    @Test
    fun `a sample without a current is left out of the average current`() {
        recorder.resume(true, 20, "AC")
        recorder.addSample(1000f, 30f)
        recorder.addSample(null, 34f)
        minutes(30)

        val session = recorder.onPowerState(false, 60, 30f, "Battery")!!

        assertEquals(1000f, session.averageCurrentMa, 0.01f)
        assertEquals(32f, session.averageTempCelsius, 0.01f)
    }

    @Test
    fun `opening the app during a session keeps its start`() {
        recorder.resume(true, 20, "AC")
        val start = time
        minutes(10)

        recorder.resume(true, 35, "AC")
        minutes(10)

        assertEquals(start, recorder.onPowerState(false, 50, 30f, "Battery")!!.startTime)
    }

    @Test
    fun `a small dip while plugged in does not lose the session`() {
        recorder.resume(true, 40, "USB")
        val start = time
        minutes(30)

        recorder.resume(true, 37, "USB")
        minutes(10)

        assertEquals(start, recorder.onPowerState(false, 36, 30f, "Battery")!!.startTime)
    }

    @Test
    fun `a session that changes nobody saw have overtaken is dropped`() {
        recorder.resume(true, 80, "AC")
        minutes(600)

        recorder.resume(true, 30, "AC")
        minutes(10)

        assertEquals(30, recorder.onPowerState(false, 50, 30f, "Battery")!!.startLevel)
    }

    @Test
    fun `the same session is not stored twice`() = runBlocking {
        val session = ChargingSession(
            startTime = 1, endTime = 2, startLevel = 1, endLevel = 2,
            isCharging = true, powerSource = "AC"
        )

        recorder.save(session)
        recorder.save(session.copy(endTime = 3))

        assertEquals(1, dao.rows.size)
    }

    private class FakeDao : ChargingSessionDao {
        val rows = mutableListOf<ChargingSession>()
        override suspend fun insert(session: ChargingSession) {
            rows += session
        }

        override suspend fun countStartingAt(startTime: Long) =
            rows.count { it.startTime == startTime }

        override suspend fun deleteById(id: Long) = Unit
        override suspend fun deleteAll() = rows.clear()
        override fun getAllSessions(): Flow<List<ChargingSession>> = flowOf(rows)
        override fun getRecentSessions(limit: Int): Flow<List<ChargingSession>> = flowOf(rows)
        override fun getSessionsFromToday(startOfDay: Long): Flow<List<ChargingSession>> =
            flowOf(rows)
    }

    @Suppress("UNCHECKED_CAST")
    private class MapPreferences : SharedPreferences, SharedPreferences.Editor {
        private val values = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = values
        override fun getString(key: String, default: String?) = values[key] as String? ?: default
        override fun getStringSet(key: String, default: MutableSet<String>?) =
            values[key] as MutableSet<String>? ?: default

        override fun getInt(key: String, default: Int) = values[key] as Int? ?: default
        override fun getLong(key: String, default: Long) = values[key] as Long? ?: default
        override fun getFloat(key: String, default: Float) = values[key] as Float? ?: default
        override fun getBoolean(key: String, default: Boolean) =
            values[key] as Boolean? ?: default

        override fun contains(key: String) = key in values
        override fun edit(): SharedPreferences.Editor = this
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private fun put(key: String, value: Any?) = apply { values[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: MutableSet<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { values.remove(key) }
        override fun clear() = apply { values.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }
}
