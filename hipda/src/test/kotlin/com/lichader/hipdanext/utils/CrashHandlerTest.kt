package com.lichader.hipdanext.utils

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.data.feedback.CrashReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** TD-46: a crash is logged and handed to the default handler at once. */
@RunWith(AndroidJUnit4::class)
class CrashHandlerTest {

    /** Runs [block] with [handler] as the default handler, as the one SimpleExceptionHandler hands crashes on to. */
    private fun withDefaultHandler(handler: Thread.UncaughtExceptionHandler?, block: () -> Unit) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(handler)
        try {
            block()
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }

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

    @Test
    fun theCrashLogHoldsTheDeviceTheBuildAndTheStackTrace() {
        Utils.getLogsDir().listFiles()!!.forEach { it.delete() }
        val crash = IllegalStateException("boom", RuntimeException("cause"))

        withDefaultHandler({ _, _ -> }) {
            SimpleExceptionHandler().uncaughtException(Thread.currentThread(), crash)
        }

        val file = Utils.getLogsDir().listFiles()!!.single()
        assertTrue(file.name, file.name.matches(Regex("crash-\\d{8}-\\d{6}\\.log")))
        val log = file.readText()
        assertEquals(
            Utils.getDeviceInfo() + "构建号 : " + BuildConfig.VERSION_CODE + "\n" + "渠道 : " + BuildConfig.CHANNEL + "\n" +
                System.lineSeparator() + Utils.getStackTrace(crash),
            log,
        )
        val report = CrashReport.parse(log)
        assertEquals(BuildConfig.VERSION_CODE.toString(), report.build.build)
        assertEquals("[崩溃] java.lang.IllegalStateException: boom", report.title)
    }

    @Test
    fun withoutADefaultHandlerTheCrashIsOnlyLogged() {
        Utils.getLogsDir().listFiles()!!.forEach { it.delete() }

        withDefaultHandler(null) {
            SimpleExceptionHandler().uncaughtException(Thread.currentThread(), RuntimeException("boom"))
        }

        assertEquals(1, Utils.getLogsDir().listFiles()!!.size)
    }
}
