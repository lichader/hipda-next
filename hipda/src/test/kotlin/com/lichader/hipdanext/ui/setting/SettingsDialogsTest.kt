package com.lichader.hipdanext.ui.setting

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.utils.Utils
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** The settings' dialogs, drawn in Compose: what each saves, and that each outlives a rotation as it was. */
@RunWith(AndroidJUnit4::class)
class SettingsDialogsTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val settings = SingletonEntryPoint.get().settings()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        TestSetup.offline()
    }

    @After
    fun tearDown() {
        HiApplication.setSettingStatus(HiApplication.IDLE)
        Utils.getLogsDir().listFiles()?.forEach { it.delete() }
    }

    private fun launch(): ActivityScenario<SettingActivity> = ActivityScenario.launch(Intent(context, SettingActivity::class.java))

    private fun row(title: String): SemanticsNodeInteraction =
        compose.onNode(hasText(title) and (hasClickAction() or isToggleable())).performScrollTo()

    private fun forum(name: String): SemanticsNodeInteraction = compose.onNode(hasText(name) and isToggleable())

    private fun shown(text: String): Boolean = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    /** Waits until [done], as files are read off the main thread. */
    private fun waitFor(done: () -> Boolean) = compose.waitUntil(10_000) {
        ShadowLooper.idleMainLooper()
        done()
    }

    private fun SemanticsNodeInteraction.customAction(label: String) {
        val action = fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }
        compose.runOnIdle { action.action() }
        compose.waitForIdle()
    }

    @Test
    fun theForumsDialogSavesTheTickedForumsInTheirOrderAndOutlivesARotation() {
        settings.forums = listOf(2, 6, 7)
        launch().use { scenario ->
            row("论坛选项").performClick()
            row("版面选择").performClick()
            compose.onNodeWithText("至少选择一个版面").assertIsDisplayed()
            forum("Discovery").assertIsOn()
            forum("PalmOS").assertIsOff()

            forum("PalmOS").performClick()
            forum("Buy & Sell").performClick()
            // PalmOS goes above Geek Talks, then above Discovery.
            forum("PalmOS").customAction("上移")
            forum("PalmOS").customAction("上移")
            forum("PalmOS").customAction("上移")

            scenario.recreate()
            forum("PalmOS").assertIsOn()
            forum("Buy & Sell").assertIsOff()
            compose.onNodeWithText("确定").performClick()

            assertEquals(listOf(12, 2, 7), settings.forums)
            assertFalse(shown("至少选择一个版面"))
            assertEquals(HiApplication.RECREATE, HiApplication.getSettingStatus())
        }
    }

    @Test
    fun aLongPressDragsAForumToItsPlace() {
        settings.forums = listOf(2, 6, 7)
        launch().use {
            row("论坛选项").performClick()
            row("版面选择").performClick()
            val height = forum("Discovery").fetchSemanticsNode().size.height.toFloat()
            // Geek Talks, dragged two rows up, goes first.
            forum("Geek Talks").performTouchInput {
                down(center)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                // Held still past the long press, then moved.
                moveBy(Offset(0f, -1f))
                repeat(10) { moveBy(Offset(0f, -height * 0.25f)) }
                up()
            }
            compose.onNodeWithText("确定").performClick()
            assertEquals(listOf(7, 2, 6), settings.forums)
        }
    }

    @Test
    fun withNoForumTickedTheDialogCanOnlyBeCancelled() {
        settings.forums = listOf(2)
        launch().use {
            row("论坛选项").performClick()
            row("版面选择").performClick()
            forum("Discovery").performClick()
            compose.onNodeWithText("确定").assertIsNotEnabled()
            forum("Discovery").performClick()
            compose.onNodeWithText("确定").assertIsEnabled()
            compose.onNodeWithText("取消").performClick()
            assertFalse(shown("至少选择一个版面"))
            assertEquals(listOf(2), settings.forums)
        }
    }

    @Test
    fun theQuietHoursDialogSetsATimeAndOutlivesARotation() {
        settings.isNotiTaskEnabled = true
        settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, true)
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, "22:30")
        launch().use { scenario ->
            row("消息通知").performClick()
            row("开始").performClick()
            compose.onNodeWithText("免打扰开始").assertIsDisplayed()

            // The minutes, then 45 on the dial.
            compose.onNode(hasText("30") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("45 minutes").performClick()

            scenario.recreate()
            compose.onNodeWithText("免打扰开始").assertIsDisplayed()
            compose.onNodeWithText("确定").performClick()

            assertEquals("22:45", settings.silentBegin)
            assertFalse(shown("免打扰开始"))
        }
    }

    private fun writeLog(name: String, modified: Long) = File(Utils.getLogsDir(), name).apply {
        writeText("log of $name")
        setLastModified(modified)
    }

    private fun openLogs() {
        row("其它").performClick()
        row("应用错误日志").performClick()
    }

    @Test
    fun theCrashLogsOpenTheirOwnLogAfterOneIsSwipedAwayAndOutliveARotation() {
        val oldest = writeLog("crash-1.log", 1_000_000)
        writeLog("crash-2.log", 2_000_000)
        val newest = writeLog("crash-3.log", 3_000_000)
        launch().use { scenario ->
            openLogs()
            waitFor { shown("crash-1.log") }
            val rows = compose.onAllNodes(hasText("crash-", substring = true) and hasClickAction()).fetchSemanticsNodes()
            assertEquals("newest first", listOf("crash-3.log", "crash-2.log", "crash-1.log"), rows.map { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text })

            scenario.recreate()
            waitFor { shown("crash-3.log") }

            compose.onNode(hasText("crash-3.log") and hasClickAction()).performTouchInput { swipeLeft() }
            waitFor { !newest.exists() && !shown("crash-3.log") }
            assertEquals("crash-3.log 已经删除", ShadowToast.getTextOfLatestToast())

            // The row now first opens its own log.
            compose.onNode(hasText("crash-2.log") and hasClickAction()).performClick()
            waitFor { shown("log of crash-2.log") }
            scenario.recreate()
            waitFor { shown("log of crash-2.log") }

            compose.onNodeWithText("复制").performClick()
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals("log of crash-2.log\n", clipboard.primaryClip!!.getItemAt(0).text.toString())
            assertFalse("the log closes", shown("log of crash-2.log"))
            assertTrue("the list stays", shown("crash-1.log"))
            assertTrue(oldest.exists())

            compose.onNodeWithText("确定").performClick()
            assertFalse(shown("crash-1.log"))
        }
    }

    @Test
    fun withoutCrashLogsTheDialogSaysSo() {
        launch().use {
            openLogs()
            waitFor { shown("没有应用错误日志") }
            compose.onNodeWithText("关闭").performClick()
            assertFalse(shown("没有应用错误日志"))
        }
    }

    @Test
    fun clearingTheImageCacheShowsHowItEndedThroughARotation() {
        launch().use { scenario ->
            row("图片与缓存").performClick()
            row("清除图片缓存").performClick()
            compose.onNodeWithText("确定").performClick()
            // The result shows for a moment: the clock moves only as the test says from here.
            compose.mainClock.autoAdvance = false
            waitFor {
                compose.mainClock.advanceTimeByFrame()
                shown("图片和头像缓存已经清除")
            }
            scenario.recreate()
            waitFor {
                compose.mainClock.advanceTimeByFrame()
                shown("图片和头像缓存已经清除")
            }
            // It closes by itself after a moment.
            compose.mainClock.advanceTimeBy(1_500)
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertFalse(shown("图片和头像缓存已经清除"))
        }
    }
}

