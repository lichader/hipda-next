package com.lichader.hipdanext

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.FragmentArgs
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.IntentActivity
import com.lichader.hipdanext.ui.UserInfoActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.nio.charset.Charset
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The lists are pages of the main screen, and the app's shortcuts and notifications open them there, each on its own
 * list: 今日新帖, the search, 消息 on 短消息 or 信息提醒, and 收藏. Each page loads only its own list, once.
 */
@RunWith(AndroidJUnit4::class)
// A phone's size, on which the rows show above the navigation bar that floats over the list.
@Config(qualifiers = "w411dp-h891dp")
class MainScreenPagesTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    /** The paths the screen asked the forum for, in order. */
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return when {
                    "forumdisplay.php" in path -> page("threads/forumdisplay-real.html")
                    "viewthread.php" in path -> page("thread/thread-real.html")
                    "my.php?item=favorites" in path -> page("lists/favorites-real.html")
                    "my.php?item=attention" in path -> page("lists/attention-real.html")
                    "pm.php?filter=privatepm" in path -> page("lists/messages-real.html")
                    "notice.php" in path -> page("lists/notices-synthetic.html")
                    "search.php?srchfrom=86400" in path -> page("lists/new-posts-p1-real.html")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        // Pictures and avatars load from nowhere: the tests count only the forum's pages.
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
    }

    /** A fixture as the forum sends it: the files are UTF-8, the forum's pages GBK. Its pictures load from nowhere. */
    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Waits until the forum's thread list has been asked for, so every request the screen makes at its start is in. */
    private fun waitForStart() = compose.waitUntil(10_000) { compose.waitForIdle(); requested.any { "forumdisplay.php" in it } }

    private fun requests(part: String) = requested.count { part in it }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun toggle(label: String) = compose.onNode(hasText(label, substring = true) and isToggleable())

    /** What a home screen shortcut starts: its action, through the old main screen's name. */
    private fun shortcut(action: String) =
        Intent(action).setComponent(ComponentName(context, "com.lichader.hipdanext.ui.MainFrameActivity"))

    /** What NotiHelper's notification opens, for [sms] new messages and [notices] new notices. */
    private fun notification(sms: Int, notices: Int) = Intent(context, IntentActivity::class.java)
        .setAction(Constants.INTENT_NOTIFICATION)
        .putExtra(Constants.EXTRA_SMS_COUNT, sms)
        .putExtra(Constants.EXTRA_THREAD_COUNT, notices)

    /** The screen IntentActivity passes [intent] on to. */
    private fun passedOn(intent: Intent): Intent = Robolectric.buildActivity(IntentActivity::class.java, intent).use { controller ->
        shadowOf(controller.create().get()).nextStartedActivity
    }

    private fun backGoesToTheForum(scenario: ActivityScenario<MainScreenActivity>) {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        tab("论坛").assertIsSelected()
        compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
    }

    @Test
    fun theNewPostsShortcutOpensNewPosts() {
        ActivityScenario.launch<MainScreenActivity>(shortcut("new_posts")).use { scenario ->
            waitForStart()
            waitFor("今日新帖")
            compose.waitUntil(10_000) { compose.waitForIdle(); requests("srchfrom=86400") > 0 }
            tab("新帖").assertIsSelected()
            assertEquals("one request for the page", 1, requests("srchfrom=86400"))
            assertEquals("no other list", 0, requests(MESSAGES) + requests("notice.php") + requests("my.php?item="))
            backGoesToTheForum(scenario)
        }
    }

    @Test
    fun theSearchShortcutOpensTheSearch() {
        ActivityScenario.launch<MainScreenActivity>(shortcut("search")).use { scenario ->
            waitForStart()
            compose.onNodeWithContentDescription("关闭搜索").assertIsDisplayed()
            compose.onNodeWithText("在 Discovery 中搜索").assertIsDisplayed()
            assertEquals("nothing searched until the words are sent", 0, requests("search.php"))
            // Back closes the search, back to the forum's threads.
            backGoesToTheForum(scenario)
            compose.onNodeWithContentDescription("关闭搜索").assertDoesNotExist()
        }
    }

    @Test
    fun theMessagesShortcutOpensMessagesOnItsMessages() {
        ActivityScenario.launch<MainScreenActivity>(shortcut("sms")).use { scenario ->
            waitForStart()
            waitFor("user_1")
            tab("消息").assertIsSelected()
            toggle("短消息").assertIsOn()
            assertEquals("one request for the list", 1, requests(MESSAGES))
            assertEquals("not the notices", 0, requests("notice.php"))
            backGoesToTheForum(scenario)
        }
    }

    @Test
    fun theFavoritesShortcutOpensSavedOnItsFavorites() {
        ActivityScenario.launch<MainScreenActivity>(shortcut("favorite")).use { scenario ->
            waitForStart()
            waitFor("全部 · 71")
            tab("收藏").assertIsSelected()
            toggle("全部").assertIsOn()
            assertEquals("one request for the list", 1, requests("my.php?item=favorites"))
            assertEquals("not 有提醒", 0, requests("my.php?item=attention"))
            backGoesToTheForum(scenario)
        }
    }

    /** On a wide window, as with the page's own tab, a favorite opens beside the list, and Back closes it first. */
    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheFavoritesShortcutsThreadsOpenBesideTheList() {
        ActivityScenario.launch<MainScreenActivity>(shortcut("favorite")).use { scenario ->
            waitFor("全部 · 71")
            compose.onNodeWithText("主题 1").performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            tab("收藏").assertIsSelected()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
        }
    }

    @Test
    fun aNotificationOfNewMessagesOpensMessagesOnItsMessages() {
        assertFalse("the app is in the background", HiApplication.isAppVisible())
        val started = passedOn(notification(sms = 2, notices = 0))
        assertEquals(MainScreenActivity::class.java.name, started.component?.className)

        ActivityScenario.launch<MainScreenActivity>(started).use { scenario ->
            waitForStart()
            waitFor("user_1")
            tab("消息").assertIsSelected()
            toggle("短消息").assertIsOn()
            assertEquals(1, requests(MESSAGES))
            assertEquals(0, requests("notice.php"))
            backGoesToTheForum(scenario)
        }
    }

    @Test
    fun aNotificationOfNewNoticesOpensMessagesOnItsNotices() {
        val started = passedOn(notification(sms = 0, notices = 2))
        assertEquals(MainScreenActivity::class.java.name, started.component?.className)

        ActivityScenario.launch<MainScreenActivity>(started).use { scenario ->
            waitForStart()
            waitFor("回复了您的帖子")
            tab("消息").assertIsSelected()
            toggle("信息提醒").assertIsOn()
            assertEquals(1, requests("notice.php"))
            assertEquals(0, requests(MESSAGES))
            backGoesToTheForum(scenario)
        }
    }

    @Test
    fun aNotificationWhileTheAppIsOpenBringsTheMainScreenBackOnItsPage() {
        Robolectric.buildActivity(MainScreenActivity::class.java).use { controller ->
            controller.setup()
            waitForStart()
            assertTrue("the app is open", HiApplication.isAppVisible())

            val started = passedOn(notification(sms = 0, notices = 2))
            assertEquals(MainScreenActivity::class.java.name, started.component?.className)
            assertTrue("back to the main screen", started.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
            assertTrue("the same main screen", started.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)

            controller.newIntent(started)
            waitFor("回复了您的帖子")
            tab("消息").assertIsSelected()
            toggle("信息提醒").assertIsOn()
            assertEquals(1, requests("notice.php"))
            assertEquals("the forum's list stays as it was", 1, requests("forumdisplay.php"))

            controller.get().onBackPressedDispatcher.onBackPressed()
            tab("论坛").assertIsSelected()
        }
    }

    /** No link names a list: a user's own address opens their profile, where 看他的帖子 is. */
    @Test
    fun aUserLinkOpensTheirProfile() {
        val link = FragmentUtils.parseUrl(HiUtils.ForumServer + "/forum/space.php?uid=200001")
        assertEquals(FragmentArgs.TYPE_USER_INFO, link?.type)
        assertFalse(link!!.isMainScreenPage)

        val intent = Intent(context, MainScreenActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse(HiUtils.ForumServer + "/forum/space.php?uid=200001"))
        ActivityScenario.launch<MainScreenActivity>(intent).use { scenario ->
            waitForStart()
            scenario.onActivity {
                val shadow = shadowOf(it)
                val profile = generateSequence { shadow.nextStartedActivity }
                    .firstOrNull { started -> started.component?.className == UserInfoActivity::class.java.name }
                assertEquals("the profile", "200001", profile?.getStringExtra(UserInfoActivity.ARG_UID))
            }
            tab("论坛").assertIsSelected()
        }
    }

    private companion object {
        /** The address of 短消息's list. */
        const val MESSAGES = "pm.php?filter=privatepm"
    }
}
