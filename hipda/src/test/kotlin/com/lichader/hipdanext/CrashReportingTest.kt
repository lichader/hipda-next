package com.lichader.hipdanext

import android.app.Application
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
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

    private fun shownDialog(text: String): AlertDialog? = ShadowDialog.getShownDialogs()
        .filterIsInstance<AlertDialog>()
        .lastOrNull { dialog: Dialog -> dialog.isShowing && dialog.findViewById<TextView>(android.R.id.message)?.text?.contains(text) == true }
            as AlertDialog?

    private fun openedUrl(): Uri = shadowOf(context).nextStartedActivity.data!!

    /** Runs the main looper until [done], as the logs are read off the main thread. */
    private fun idleUntil(done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!done()) {
            check(System.currentTimeMillis() < deadline) { "timed out" }
            Thread.sleep(10)
            ShadowLooper.idleMainLooper()
        }
    }

    @Test
    fun theLaunchAfterACrashOffersToReportIt() {
        writeCrashLog()
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use {
            idleUntil { shownDialog("上次意外退出") != null }
            val dialog = shownDialog("上次意外退出")
            assertNotNull("the crash dialog", dialog)
            assertNull("asked once", CrashLogs(context).unasked())

            dialog!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            ShadowLooper.idleMainLooper()

            val url = openedUrl()
            assertEquals("/lichader/hipda-next/issues/new", url.path)
            assertEquals("crash.yml", url.getQueryParameter("template"))
            assertEquals("1360", url.getQueryParameter("build"))
            assertTrue(url.getQueryParameter("stacktrace")!!.startsWith("java.lang.IllegalStateException: test"))
        }
    }

    @Test
    fun withoutACrashTheLaunchAsksNothing() {
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use {
            ShadowLooper.idleMainLooper()
            assertNull(shownDialog("上次意外退出"))
        }
    }

    /** Taps 意见反馈 on the settings screen, waits for the form or the question, then does [then] while the screen is open. */
    private fun clickFeedback(then: () -> Unit = {}) {
        ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java)).use {
            compose.onNodeWithText("意见反馈").performScrollTo().performClick()
            idleUntil { shadowOf(context).peekNextStartedActivity() != null || shownDialog("错误日志附在反馈里") != null }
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
            shownDialog("错误日志附在反馈里")!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            ShadowLooper.idleMainLooper()
        }

        val log = openedUrl().getQueryParameter("log")!!
        assertTrue(log, log.startsWith("[崩溃] java.lang.IllegalStateException: test\n版本：2-alpha.1360+abc1234"))
    }
}
