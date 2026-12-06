package com.lichader.hipdanext.utils

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog

/** Every log line is tagged HiLogger and starts with the calling file and method. */
@RunWith(AndroidJUnit4::class)
class LoggerTest {

    @Before
    fun setUp() = ShadowLog.clear()

    private fun logged() = ShadowLog.getLogsForTag("HiLogger")

    @Test
    fun aMessageStartsWithTheCallersFileAndMethod() {
        Logger.e("boom")

        assertEquals("LoggerTest.kt.aMessageStartsWithTheCallersFileAndMethod(): boom", logged().single().msg)
    }

    @Test
    fun eachLevelLogsWithItsPriorityAndThrowable() {
        val thr = RuntimeException("cause")
        assertTrue(Logger.isDebug())

        Logger.v("v")
        Logger.v("v", thr)
        Logger.d("d")
        Logger.d("d", thr)
        Logger.i("i")
        Logger.i("i", thr)
        Logger.w("w")
        Logger.w("w", thr)
        Logger.e("e")
        Logger.e("e", thr)

        val prefix = "LoggerTest.kt.eachLevelLogsWithItsPriorityAndThrowable(): "
        assertEquals(
            listOf(
                Log.VERBOSE to "v", Log.VERBOSE to "v", Log.DEBUG to "d", Log.DEBUG to "d", Log.INFO to "i", Log.INFO to "i",
                Log.WARN to "w", Log.WARN to "w", Log.ERROR to "e", Log.ERROR to "e",
            ).map { (type, msg) -> type to prefix + msg },
            logged().map { it.type to it.msg },
        )
        assertEquals(listOf(null, thr, null, thr, null, thr, null, thr, null, thr), logged().map { it.throwable })
    }

    @Test
    fun aThrowableAloneIsLoggedWithAFixedMessage() {
        val thr = RuntimeException("cause")

        Logger.w(thr)
        Logger.e(thr)

        val prefix = "LoggerTest.kt.aThrowableAloneIsLoggedWithAFixedMessage(): "
        assertEquals(listOf(Log.WARN to prefix + "warining", Log.ERROR to prefix + "error"), logged().map { it.type to it.msg })
        logged().forEach { assertSame(thr, it.throwable) }
    }

    @Test
    fun aNullMessageOrThrowableIsLogged() {
        Logger.v(null as String?)
        Logger.d(null as String?)
        Logger.i(null as String?)
        Logger.w(null as String?)
        Logger.e(null as String?)
        Logger.e("e", null)

        val prefix = "LoggerTest.kt.aNullMessageOrThrowableIsLogged(): "
        assertEquals(List(5) { prefix + "null" } + (prefix + "e"), logged().map { it.msg })
    }
}
