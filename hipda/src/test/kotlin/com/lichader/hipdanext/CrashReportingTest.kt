package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.feedback.CrashLogs
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Reporting a crash after the next launch, and 意见反馈 on the settings screen (docs/feedback.md). */
@RunWith(AndroidJUnit4::class)
class CrashReportingTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
    }

    private fun writeCrashLog() = File(File(context.filesDir, "logs").apply { mkdirs() }, "crash-20261203-120000.log").writeText(
        """
        设备名称 : Pixel 11 Pro Fold
        系统版本 : 17
        客户端版本 : 2-alpha.1360+abc1234
        构建号 : 1360
        渠道 : alpha

        java.lang.IllegalStateException: test
        	at com.lichader.hipdanext.ui.ThreadDetailFragment.onCreate(SourceFile:12)
        """.trimIndent(),
    )

    /** Whether a dialog saying [text] shows. */
    private fun shown(text: String): Boolean =
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun openedUrl(): Uri = shadowOf(context).nextStartedActivity.data!!

    /** Waits until [done], as the logs are read off the main thread. */
    private fun idleUntil(done: () -> Boolean) = compose.waitUntil(10_000) {
        ShadowLooper.idleMainLooper()
        done()
    }

    @Test
    fun theLaunchAfterACrashOffersToReportIt() {
        writeCrashLog()
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use {
            idleUntil { shown("上次意外退出") }
            assertNull("asked once", CrashLogs(context).unasked())

            compose.onNodeWithText("报告").performClick()
            compose.waitForIdle()
            assertFalse("the question closes", shown("上次意外退出"))

            val url = openedUrl()
            assertEquals("/lichader/hipda-next/issues/new", url.path)
            assertEquals("crash.yml", url.getQueryParameter("template"))
            assertEquals("1360", url.getQueryParameter("build"))
            assertTrue(url.getQueryParameter("stacktrace")!!.startsWith("java.lang.IllegalStateException: test"))
        }
    }

    @Test
    fun theQuestionOutlivesARotationAndIsAskedOnce() {
        writeCrashLog()
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use { scenario ->
            idleUntil { shown("上次意外退出") }
            scenario.recreate()
            idleUntil { shown("上次意外退出") }
            assertEquals("one question", 1, compose.onAllNodes(hasText("应用上次意外退出")).fetchSemanticsNodes().size)

            compose.onNodeWithText("不用了").performClick()
            compose.waitForIdle()
            assertFalse(shown("上次意外退出"))
            scenario.recreate()
            compose.waitForIdle()
            assertFalse("not asked again", shown("上次意外退出"))
        }
    }

    @Test
    fun withoutACrashTheLaunchAsksNothing() {
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use {
            compose.waitForIdle()
            assertFalse(shown("上次意外退出"))
        }
    }

    /** Taps 意见反馈 on the settings screen, waits for the form or the question, then does [then] while the screen is open. */
    private fun clickFeedback(then: () -> Unit = {}) {
        ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java)).use {
            compose.onNodeWithText("意见反馈").performScrollTo().performClick()
            idleUntil { shadowOf(context).peekNextStartedActivity() != null || shown("错误日志附在反馈里") }
            then()
        }
    }

    @Test
    fun feedbackOpensTheFormFilledInWithThisBuild() {
        clickFeedback()

        val url = openedUrl()
        assertEquals("feedback.yml", url.getQueryParameter("template"))
        assertEquals(BuildConfig.VERSION_CODE.toString(), url.getQueryParameter("build"))
        assertNull(url.getQueryParameter("log"))
    }

    @Test
    fun feedbackOffersToAttachARecentCrash() {
        writeCrashLog()
        clickFeedback {
            compose.onNodeWithText("附上").performClick()
            idleUntil { shadowOf(context).peekNextStartedActivity() != null }
        }

        val log = openedUrl().getQueryParameter("log")!!
        assertTrue(log, log.startsWith("[崩溃] java.lang.IllegalStateException: test\n版本：2-alpha.1360+abc1234"))
    }
}
