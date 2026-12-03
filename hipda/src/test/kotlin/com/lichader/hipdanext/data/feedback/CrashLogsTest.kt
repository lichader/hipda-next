package com.lichader.hipdanext.data.feedback

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Which crash logs the app offers to report. */
@RunWith(AndroidJUnit4::class)
class CrashLogsTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val now = 1_800_000_000_000L
    private val crashLogs = CrashLogs(context) { now }

    private fun log(name: String, daysAgo: Double) = File(File(context.filesDir, "logs").apply { mkdirs() }, name).apply {
        writeText("java.lang.IllegalStateException: test")
        setLastModified(now - (daysAgo * TimeUnit.DAYS.toMillis(1)).toLong())
    }

    @Test
    fun theNewestRecentCrashIsOffered() {
        log("crash-20261120-100000.log", daysAgo = 10.0)
        val newest = log("crash-20261201-100000.log", daysAgo = 2.0)
        log("crash-20261130-100000.log", daysAgo = 3.0)
        log("notes.txt", daysAgo = 1.0)

        assertEquals(newest, crashLogs.newestRecent())
        assertEquals(newest, crashLogs.unasked())
    }

    @Test
    fun crashesOlderThanAWeekAreNotOffered() {
        log("crash-20261120-100000.log", daysAgo = 8.0)

        assertNull(crashLogs.newestRecent())
        assertNull(crashLogs.unasked())
    }

    @Test
    fun theUserIsAskedAboutACrashOnce() {
        val first = log("crash-20261201-100000.log", daysAgo = 2.0)
        crashLogs.markAsked(first)
        assertNull(crashLogs.unasked())
        assertEquals("意见反馈 can still attach it", first, crashLogs.newestRecent())

        val second = log("crash-20261202-100000.log", daysAgo = 1.0)
        assertEquals(second, crashLogs.unasked())
    }
}
