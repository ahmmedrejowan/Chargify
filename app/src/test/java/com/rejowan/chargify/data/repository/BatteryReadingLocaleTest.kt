package com.rejowan.chargify.data.repository

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class BatteryReadingLocaleTest {

    private val before = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(before)

    private fun readIn(locale: Locale) {
        Locale.setDefault(locale)
        val context = mockk<Context>()
        every { context.getSystemService(any<String>()) } returns mockk<BatteryManager>()
        val values = mapOf(
            BatteryManager.EXTRA_LEVEL to 57,
            BatteryManager.EXTRA_SCALE to 100,
            BatteryManager.EXTRA_VOLTAGE to 4123,
            BatteryManager.EXTRA_TEMPERATURE to 312
        )
        val intent = mockk<Intent>()
        every { intent.getIntExtra(any(), any()) } answers {
            values[firstArg<String>()] ?: secondArg()
        }
        every { intent.getStringExtra(any()) } returns "Li-ion"
        val repository = BatteryRepositoryImpl(context, mockk(relaxed = true))

        repository.processIntent(intent)

        assertEquals(4.12f, repository.batteryState.value.voltage, 0.0001f)
        assertEquals(57, repository.batteryState.value.chargeLevel)
    }

    @Test
    fun `the battery is read in German`() = readIn(Locale.GERMANY)

    @Test
    fun `the battery is read in French`() = readIn(Locale.FRANCE)

    @Test
    fun `the battery is read in Arabic`() = readIn(Locale("ar", "EG"))
}
