package com.rejowan.chargify.data.repository

import android.app.AppOpsManager
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppUsageVisibilityTest {

    @Test
    fun `the app may look up apps that have a launcher icon, and no more`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val queries = manifest.substringAfter("<queries>", "").substringBefore("</queries>")

        assertTrue("android.intent.action.MAIN" in queries)
        assertTrue("android.intent.category.LAUNCHER" in queries)
        assertFalse("QUERY_ALL_PACKAGES" in manifest)
    }

    @Test
    fun `time spent in an app that cannot be looked up is still listed`() {
        val used = mockk<UsageStats> {
            every { packageName } returns "com.example.hidden"
            every { totalTimeInForeground } returns 600_000L
            every { lastTimeUsed } returns 1_000L
        }
        val usage = mockk<UsageStatsManager>()
        every { usage.queryUsageStats(any(), any(), any()) } returns listOf(used)
        val packages = mockk<PackageManager>()
        every { packages.getApplicationInfo(any<String>(), any<Int>()) } throws
            mockk<PackageManager.NameNotFoundException>(relaxed = true)
        val appOps = mockk<AppOpsManager>()
        every { appOps.checkOpNoThrow(any<String>(), any(), any()) } returns
            AppOpsManager.MODE_ALLOWED
        val context = mockk<Context>()
        every { context.packageName } returns "com.rejowan.chargify"
        every { context.packageManager } returns packages
        every { context.getSystemService(Context.APP_OPS_SERVICE) } returns appOps
        every { context.getSystemService(Context.USAGE_STATS_SERVICE) } returns usage
        mockkStatic(Process::class)
        try {
            every { Process.myUid() } returns 10_000

            val list = AppUsageRepository(context).getTodayUsageStats()

            assertEquals(listOf("com.example.hidden" to 600_000L), list.map { it.appName to it.usageTimeMs })
        } finally {
            unmockkStatic(Process::class)
        }
    }
}
