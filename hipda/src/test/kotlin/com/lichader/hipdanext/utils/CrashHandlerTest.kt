package com.lichader.hipdanext.utils

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** TD-46: a crash is logged and handed to the default handler at once. */
@RunWith(AndroidJUnit4::class)
class CrashHandlerTest {

    @Test
    fun aCrashIsLoggedAndHandedOnWithoutWaiting() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        var handedOn: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> handedOn = e }
        try {
            val crash = RuntimeException("boom")
            val start = System.nanoTime()

            SimpleExceptionHandler().uncaughtException(Thread.currentThread(), crash)

            val millis = (System.nanoTime() - start) / 1_000_000
            assertSame(crash, handedOn)
            assertTrue("took $millis ms", millis < 1000)
            assertTrue(Utils.getLogsDir().listFiles()!!.any { it.name.startsWith("crash-") })
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }
}
