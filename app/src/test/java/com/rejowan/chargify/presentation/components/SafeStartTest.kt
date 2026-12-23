package com.rejowan.chargify.presentation.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.Test

class SafeStartTest {

    @Test
    fun `a missing app is reported instead of crashing`() {
        val context = mockk<Context>()
        val intent = mockk<Intent>()
        val toast = mockk<Toast>(relaxed = true)
        // A relaxed mock invents a new cause for every cause, and a failing test then never ends.
        val missing = mockk<ActivityNotFoundException>(relaxed = true)
        every { missing.cause } returns null
        every { context.startActivity(intent) } throws missing
        mockkStatic(Toast::class)
        try {
            every { Toast.makeText(context, any<Int>(), any()) } returns toast

            context.startActivitySafely(intent)

            verify { toast.show() }
        } finally {
            unmockkStatic(Toast::class)
        }
    }
}
