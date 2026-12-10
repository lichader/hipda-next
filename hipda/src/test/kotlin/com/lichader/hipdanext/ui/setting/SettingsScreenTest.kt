package com.lichader.hipdanext.ui.setting

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.service.NotifyCategory
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.theme.TextScale
import java.io.File
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

/** The settings in Compose: their pages, what each option saves, and the layouts by window size. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(context)

    @After
    fun tearDown() = HiApplication.setSettingStatus(HiApplication.IDLE)

    private fun launch(): ActivityScenario<SettingActivity> = ActivityScenario.launch(Intent(context, SettingActivity::class.java))

    /** The row titled [title]: the tap target, not a group label of the same name. */
    private fun row(title: String): SemanticsNodeInteraction =
        compose.onNode(hasText(title) and (hasClickAction() or isToggleable())).performScrollTo()

    private fun open(page: String) = row(page).performClick()

    private fun shows(vararg titles: String) = titles.forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }

    private fun back(scenario: ActivityScenario<SettingActivity>) {
        // A tap's page shows on the next frame, and with it the screen's own Back.
        compose.waitForIdle()
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun choose(setting: String, choice: String) {
        row(setting).performClick()
        compose.onNodeWithText(choice).performClick()
    }

    @Test
    fun eachPageShowsItsOptions() {
        launch().use { scenario ->
            shows("论坛选项", "外观与字号", "消息通知", "图片与缓存", "其它")
            compose.onNodeWithText("用户界面").assertDoesNotExist()
            shows("更新", "检查更新", "更新渠道", "自动检查更新", "意见反馈", "关于 HiPDA Next")
            val pages = linkedMapOf(
                "论坛选项" to listOf("版面选择", "小尾巴", "发帖添加小尾巴", "尾巴文字", "尾巴链接"),
                "外观与字号" to listOf(
                    "预览", "帖子文字预览。\n调整下面的字体大小，这里会跟着变化。", "字体大小", "自定义", "字体", "系统默认", "更多字体…",
                    "浅色", "深色主题", "黑色", "字体库", "下载或导入字体，管理已有的字体",
                ),
                "消息通知" to listOf(
                    "接收通知", "通知声音", "通知类别", "短消息", "帖子提醒", "应用更新", "点一项打开系统里这个类别的设置，在那里开关、改声音。",
                    "免打扰", "免打扰时段", "开始", "结束",
                ),
                "图片与缓存" to listOf("图片缓存大小", "清除缓存", "清除图片缓存"),
                "其它" to listOf("换手机", "导出与导入设置", "把这台手机上的设置做成文件，在新手机上导入", "调试功能", "论坛服务器", "排错调试模式", "应用错误日志"),
                "关于 HiPDA Next" to listOf("维护者 ：lichader\n原作者 ：绿皮怪兽", "更新记录", "感谢"),
            )
            for ((page, options) in pages) {
                open(page)
                shows(*options.toTypedArray())
                back(scenario)
            }
            // The blacklist is in the main screen's drawer now.
            open("论坛选项")
            compose.onNodeWithText("黑名单", substring = true).assertDoesNotExist()
        }
    }

    @Test
    fun switchesSaveUnderTheirKeys() {
        launch().use { scenario ->
            open("论坛选项")
            row("发帖添加小尾巴").assertIsOff().performClick().assertIsOn()
            assertTrue(prefs.getBoolean(HiSettingsHelper.PERF_ADDTAIL, false))
            back(scenario)

            open("外观与字号")
            // The old screens are gone, and with them their options: the thread screen's switch and 旧界面. 头像显示 and
            // 屏幕方向 went too: avatars always show, and the screen follows the system's rotation.
            for (gone in listOf("使用新帖子页", "旧界面", "圆形头像", "标题栏动态隐藏", "浮动按钮动态隐藏", "浮动按钮放在左侧", "列表触摸效果", "展开常用菜单", "头像显示", "屏幕方向")) {
                compose.onNodeWithText(gone).assertDoesNotExist()
            }
            back(scenario)

            open("消息通知")
            row("免打扰时段").assertIsNotEnabled()
            row("接收通知").performClick()
            assertTrue(prefs.getBoolean(HiSettingsHelper.PERF_NOTI_TASK_ENABLED, false))
            // The notification check is scheduled at once.
            val checks = WorkManager.getInstance(context).getWorkInfosForUniqueWork("noti_work").get()
            assertEquals(WorkInfo.State.ENQUEUED, checks.single().state)
            // The hours matter only while 免打扰时段 is on.
            row("开始").assertIsNotEnabled()
            row("结束").assertIsNotEnabled()
            row("免打扰时段").performClick()
            assertTrue(prefs.getBoolean(HiSettingsHelper.PERF_NOTI_SILENT_MODE, false))
            row("开始").assertIsEnabled()
            row("结束").assertIsEnabled()
            back(scenario)

            open("其它")
            row("排错调试模式").performClick()
            assertTrue(prefs.getBoolean(HiSettingsHelper.PERF_ERROR_REPORT_MODE, false))
            back(scenario)

            row("自动检查更新").assertIsOn().performClick()
            assertFalse(prefs.getBoolean(UpdateSettings.KEY_AUTO_CHECK, true))
        }
    }

    @Test
    fun eachNotificationCategoryShowsWhetherItIsOnAndOpensItsSystemSettings() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(NotifyCategory.Updates.channelId, "应用更新", NotificationManager.IMPORTANCE_NONE))
        launch().use { scenario ->
            open("消息通知")
            shows("开", "回复、引用我，收藏的帖子有新回复 · 开", "关")

            row("短消息").performClick()
            val opened = shadowOf(context).nextStartedActivity
            assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, opened.action)
            assertEquals(NotifyCategory.Messages.channelId, opened.getStringExtra(Settings.EXTRA_CHANNEL_ID))
            assertEquals(context.packageName, opened.getStringExtra(Settings.EXTRA_APP_PACKAGE))

            // Back from the system's settings, with the app's notifications turned off there: each shows 关.
            shadowOf(manager).setNotificationsEnabled(false)
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            shows("回复、引用我，收藏的帖子有新回复 · 关")
            compose.onNodeWithText("开").assertDoesNotExist()
        }
    }

    @Test
    fun theAutostartCardShowsOnlyOnPhonesThatNeedItUntilHidden() {
        SingletonEntryPoint.get().settings().isNotiTaskEnabled = true
        launch().use {
            open("消息通知")
            compose.onNodeWithText("关掉应用后可能收不到通知").assertDoesNotExist()
        }
        ShadowBuild.setManufacturer("Xiaomi")
        launch().use {
            open("消息通知")
            shows("关掉应用后可能收不到通知", "这台手机要允许 HiPDA Next 自启动，才能在后台检查新消息。", "去系统设置")
            compose.onNodeWithText("不再提示").performScrollTo().performClick()
            compose.onNodeWithText("关掉应用后可能收不到通知").assertDoesNotExist()
            assertTrue(prefs.getBoolean(HiSettingsHelper.PERF_AUTOSTART_CARD_HIDDEN, false))
        }
        launch().use {
            open("消息通知")
            compose.onNodeWithText("关掉应用后可能收不到通知").assertDoesNotExist()
        }
    }

    @Test
    @Config(sdk = [24])
    fun beforeAndroid8TheCategoriesAreTheAppsOwnSwitches() {
        launch().use {
            open("消息通知")
            row("帖子提醒").assertIsOn().performClick().assertIsOff()
            assertFalse(prefs.getBoolean(NotifyCategory.Threads.pref, true))
            row("短消息").assertIsOn()
            compose.onNodeWithText("点一项打开系统里这个类别的设置，在那里开关、改声音。").assertDoesNotExist()
        }
    }

    @Test
    fun choicesAndTextSaveUnderTheirKeys() {
        launch().use { scenario ->
            open("论坛选项")
            row("尾巴文字").performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("我的尾巴")
            compose.onNodeWithText("确定").performClick()
            assertEquals("我的尾巴", prefs.getString(HiSettingsHelper.PERF_TAILTEXT, null))
            // Longer than the forum allows: refused, as before.
            row("尾巴文字").performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("这条尾巴写得实在太长了")
            compose.onNodeWithText("确定").performClick()
            assertEquals("我的尾巴", prefs.getString(HiSettingsHelper.PERF_TAILTEXT, null))
            back(scenario)

            open("图片与缓存")
            choose("图片缓存大小", "1G")
            assertEquals("1024", prefs.getString(HiSettingsHelper.PERF_CACHE_SIZE_IN_MB, null))
            back(scenario)

            choose("更新渠道", "测试版")
            assertEquals("alpha", prefs.getString(UpdateSettings.KEY_CHANNEL, null))
        }
    }

    @Test
    fun theAppearancePreviewFollowsTheTextSize() {
        launch().use { scenario ->
            open("外观与字号")
            val preview = { compose.onNodeWithText("帖子文字预览", substring = true).textLayout() }
            // The post text size, with lines one and a half times its size apart, at the system's text size.
            assertEquals(17f, preview().layoutInput.style.fontSize.value)
            assertEquals(1.5f, preview().layoutInput.style.lineHeight.value)
            assertTrue(preview().layoutInput.style.lineHeight.isEm)
            assertEquals(1f, preview().layoutInput.density.fontScale)
            compose.onNodeWithContentDescription("字体大小").assertDoesNotExist()

            row("自定义").performClick()
            assertEquals(100, prefs.getInt(TextScale.KEY, -1))
            // While the slider is dragged, only the preview takes the size.
            val slider = compose.onNodeWithContentDescription("字体大小").performScrollTo()
            slider.performTouchInput {
                down(center)
                moveTo(percentOffset(0.55f, 0.5f))
                moveTo(percentOffset(0.6f, 0.5f))
            }
            val dragged = preview().layoutInput.density.fontScale
            assertTrue(dragged > 1.3f)
            assertEquals(100, prefs.getInt(TextScale.KEY, -1))
            scenario.onActivity { assertEquals(1f, it.resources.configuration.fontScale) }
            compose.onNodeWithText("${(dragged * 100).roundToInt()}%").assertExists()

            // Let go, the size is saved and the screen takes it, still on the page.
            slider.performTouchInput { up() }
            compose.waitForIdle()
            assertEquals((dragged * 100).roundToInt(), prefs.getInt(TextScale.KEY, -1))
            scenario.onActivity { assertEquals(dragged, it.resources.configuration.fontScale) }
            assertEquals(dragged, preview().layoutInput.density.fontScale)

            row("黑色").performClick()
            assertEquals(HiSettingsHelper.THEME_BLACK, prefs.getString(HiSettingsHelper.PERF_DARK_THEME, null))
        }
    }

    @Test
    fun theAppearancePageOpensTheFontsPage() {
        launch().use { scenario ->
            open("外观与字号")
            row("字体库").performClick()
            compose.onNodeWithText("导入字体").performScrollTo().assertIsDisplayed()
            // Back goes to 外观与字号, then to the list.
            back(scenario)
            shows("字体大小")
            // 更多字体… opens it too.
            compose.onNodeWithText("更多字体…").performScrollTo().performClick()
            compose.onNodeWithText("导入字体").performScrollTo().assertIsDisplayed()
            back(scenario)
            back(scenario)
            row("检查更新").assertIsDisplayed()
        }
    }

    @Test
    fun theAppearanceSheetOpensTheFontsPage() {
        ActivityScenario.launch<SettingActivity>(SettingActivity.fontsIntent(context)).use {
            compose.onNodeWithText("导入字体").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun theLegacyFontButtonOpensTheAppearancePage() {
        ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java).putExtra(SettingActivity.EXTRA_APPEARANCE, true)).use {
            compose.onNodeWithText("帖子文字预览", substring = true).assertIsDisplayed()
        }
    }

    private fun SemanticsNodeInteraction.textLayout() = performScrollTo().fetchSemanticsNode().let { node ->
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        layouts.single()
    }

    @Test
    fun clearingTheImageCacheIsUnderImagesAndCache() {
        launch().use { scenario ->
            open("其它")
            compose.onNodeWithText("清除图片缓存").assertDoesNotExist()
            back(scenario)

            open("图片与缓存")
            // 清除网络缓存 is where the forum can't be opened, beside 重试.
            compose.onNodeWithText("清除网络缓存").assertDoesNotExist()
            row("清除图片缓存").performClick()
            compose.onNodeWithText("清除图片和头像缓存？").assertIsDisplayed()
            compose.onNodeWithText("取消").performClick()
            assertEquals("nothing cleared yet", HiApplication.IDLE, HiApplication.getSettingStatus())
            row("清除图片缓存").performClick()
            compose.onNodeWithText("清除图片和头像缓存？").assertIsDisplayed()
            compose.onNodeWithText("确定").performClick()
            assertEquals("the app restarts on the way back, as before", HiApplication.RESTART, HiApplication.getSettingStatus())
        }
    }

    @Test
    fun theTransferPageExportsAFileAndSaysInPlaceWhenAFileIsNoSettingsFile() {
        launch().use { scenario ->
            open("其它")
            open("导出与导入设置")
            shows(
                "换手机时，在这里导出一个设置文件，用微信、邮件或网盘传到新手机，在新手机上导入。也可以在登录面板里导入。",
                "文件里有", "这台手机上的设置", "版面、小尾巴、外观与字号、消息通知、关键词屏蔽",
                "文件里没有", "账号和密码", "在新手机上重新登录。收藏和屏蔽的用户存在论坛账号里，登录后就有",
                "草稿、浏览记录、导入的字体文件", "只留在这台手机上",
            )

            compose.onNodeWithText("导出设置文件").performScrollTo().performClick()
            // The file is written off the main thread.
            compose.waitUntil(5_000) {
                var started = false
                scenario.onActivity { started = shadowOf(it).peekNextStartedActivity() != null }
                started
            }
            scenario.onActivity {
                val chooser = shadowOf(it).nextStartedActivity
                assertEquals(Intent.ACTION_CHOOSER, chooser.action)
                val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
                assertEquals("application/json", send.type)
                val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
                assertEquals("content", uri.scheme)
            }

            compose.onNodeWithText("导入设置文件").performScrollTo().performClick()
            compose.waitForIdle()
            val notes = File(context.cacheDir, "notes.json").apply { writeText("""{"note":"hello"}""") }
            scenario.onActivity {
                val shadow = shadowOf(it)
                val picker = shadow.nextStartedActivityForResult
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action)
                shadow.receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(notes)))
            }
            compose.waitUntil(5_000) { compose.onAllNodesWithText("这不是 HiPDA Next 的设置文件").fetchSemanticsNodes().isNotEmpty() }
            // Back goes to 其它.
            back(scenario)
            shows("调试功能")
        }
    }

    @Test
    fun anOpenPageSurvivesRecreation() {
        launch().use { scenario ->
            open("消息通知")
            scenario.recreate()
            compose.onNodeWithText("接收通知").assertIsDisplayed()
            back(scenario)
            row("检查更新").assertIsDisplayed()
        }
    }

    @Test
    fun backGoesFromAPageToTheListThenOut() {
        launch().use { scenario ->
            open("其它")
            compose.onNodeWithContentDescription("返回").performClick()
            row("检查更新").assertIsDisplayed()
            open("其它")
            back(scenario)
            row("检查更新").assertIsDisplayed()
            back(scenario)
            scenario.onActivity { assertTrue("closed", it.isFinishing) }
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aWideWindowShowsThePageBesideTheList() {
        launch().use { scenario ->
            compose.onNodeWithText("选择一项设置").assertIsDisplayed()
            open("消息通知")
            row("消息通知").assertIsSelected()
            row("接收通知").assertIsDisplayed()
            row("图片与缓存").assertIsDisplayed()
            // Back closes the page; the list stays.
            back(scenario)
            compose.onNodeWithText("选择一项设置").assertIsDisplayed()
            compose.onNodeWithText("接收通知").assertDoesNotExist()
            scenario.recreate()
            row("图片与缓存").assertIsDisplayed()
        }
    }
}
