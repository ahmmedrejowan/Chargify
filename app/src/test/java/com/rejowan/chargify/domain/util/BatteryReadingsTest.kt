package com.rejowan.chargify.domain.util

import com.rejowan.chargify.data.model.SessionStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReadingsTest {

    @Test
    fun `a current the device cannot report is no reading`() {
        assertNull(BatteryReadings.milliamps(Int.MIN_VALUE))
        assertNull(BatteryReadings.milliamps(0))
        assertEquals(-450f, BatteryReadings.milliamps(-450_000)!!, 0.001f)
        assertEquals(800f, BatteryReadings.milliamps(800)!!, 0.001f)
    }

    @Test
    fun `an average with no readings is not zero`() {
        assertNull(SessionStats().averageCurrentMa)
    }

    @Test
    fun `nonsense stored by earlier versions is not shown`() {
        assertFalse(BatteryReadings.isPlausibleCurrent(2147483648f))
        assertFalse(BatteryReadings.isPlausibleCurrent(0f))
        assertTrue(BatteryReadings.isPlausibleCurrent(1500f))
    }
}
