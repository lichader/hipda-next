package com.lichader.hipdanext

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.testing.joinBlocking
import com.lichader.hipdanext.ui.SmsActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import org.robolectric.annotation.Config

/** The main screen against a forum serving real, scrubbed pages: the threads are 主题 N, their posts 内容 N. */
@RunWith(AndroidJUnit4::class)
class ListAndThreadTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    /** The paths the screen asked the forum for, in order. */
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())

    /** The forum fails to add to favorites, as when it is down. */
    @Volatile
    private var addFails = false
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        val list = page("threads/forumdisplay-real.html")
        val thread = page("thread/thread-real.html")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return when {
                    "forumdisplay.php" in path -> list
                    "viewthread.php" in path -> thread
                    "action=add" in path -> if (addFails) MockResponse().setResponseCode(500) else xml("favorites/add-real.xml")
                    "my.php?item=favorites" in path -> page("lists/favorites-real.html")
                    "my.php?item=attention" in path -> page("lists/attention-real.html")
                    "pm.php?filter=privatepm" in path -> page("lists/messages-real.html")
                    "my.php?item=threads" in path -> page("lists/my-threads-real.html")
                    "my.php?item=posts" in path -> page("lists/my-replies-real.html")
                    "notice.php" in path -> page("lists/notices-synthetic.html")
                    "search.php?srchtype=title" in path -> page("lists/search-title-p1-real.html")
                    "search.php?srchtype=fulltext" in path -> page("lists/search-fulltext-real.html")
                    "gotopost.php" in path || "goto=findpost" in path -> page("thread/thread-real.html")
                    "search.php?srchfrom=86400" in path -> page("lists/new-posts-p1-real.html")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        // Pictures and avatars load from nowhere: the tests count only the forum's pages.
        TestSetup.useForum(base, TestSetup.NOWHERE)
    }

    /** An `inajax` reply as the forum sends it, in GBK. */
    private fun xml(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText()
        return MockResponse().setHeader("Content-Type", "application/xml; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    /** The test server's address, in place of the forum's. */
    private val base get() = server.url("/").toString().trimEnd('/')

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

    /** The navigation bar and 发帖 are at the bottom of the list, [width] wide, not across the window. */
    private fun assertInTheList(width: Dp) {
        val bar = compose.onNode(hasText("我的") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertIsDisplayed().getBoundsInRoot()
        val button = compose.onNodeWithContentDescription("发帖").assertIsDisplayed().getBoundsInRoot()
        assertTrue("the bar ends near the list's edge", bar.right <= width && bar.right > width - 40.dp)
        assertTrue("发帖 is in the list", button.right <= width)
        assertTrue("the thread's place is beside the list", compose.onNodeWithText("选择一个帖子").getBoundsInRoot().left >= width)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheThreadOpensBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            // An unfolded foldable's width: the bar and 发帖 at the bottom of a list 328 dp wide.
            assertInTheList(328.dp)

            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
            compose.onNode(hasText("主题 3") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
            compose.onNodeWithContentDescription("返回").assertDoesNotExist()
            // The list made wider stays so.
            compose.onNodeWithContentDescription("列表分隔条").performCustomAccessibilityActionWithLabel("加宽列表")

            scenario.recreate()
            waitFor("内容 1")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            assertInTheList(368.dp)
        }
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun onATabletTheListIsWiderAndTheForumsAreBehindTheMenu() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            assertInTheList(400.dp)
            // No drawer stays open beside the list.
            compose.onNodeWithText("浏览记录").assertDoesNotExist()
            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
            // Collapsed, the list stays so through recreation, and comes back.
            compose.onNodeWithContentDescription("收起列表").performClick()
            scenario.recreate()
            waitFor("内容 1")
            compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
            compose.onNodeWithContentDescription("展开列表").performClick()
            compose.onNodeWithContentDescription("论坛列表").performClick()
            compose.onNodeWithText("设置").assertIsDisplayed()
        }
    }

    @Test
    // A phone's size, on which 主题 3 shows above the navigation bar that floats over the list.
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneTheThreadOpensOnItsOwn() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
            compose.onNodeWithText("主题 3").performClick()
            scenario.onActivity {
                assertEquals(ThreadScreenActivity::class.java.name, shadowOf(it).nextStartedActivity.component?.className)
            }
        }
    }

    private fun saveHistory(tid: String, title: String) =
        SingletonEntryPoint.get().historyDao().saveHistoryInBackground(tid, "2", title, "200001", "作者甲", "2026-12-1").joinBlocking()

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aThreadBesideTheListAddsItselfToFavorites() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("主题 3")
            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")

            ShadowToast.reset()
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("添加收藏").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); ShadowToast.getTextOfLatestToast() != null }

            assertEquals("此主题已成功添加到收藏夹中", ShadowToast.getTextOfLatestToast().toString())
            assertEquals("one request", 1, requested.count { "my.php?item=favorites&action=add" in it })
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("取消收藏").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aFavoriteTheForumDidntTakeShowsAsNotSavedAgain() {
        addFails = true
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("主题 3")
            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")

            ShadowToast.reset()
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("添加收藏").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); ShadowToast.getTextOfLatestToast() != null }

            assertTrue(ShadowToast.getTextOfLatestToast().toString().startsWith("添加失败"))
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("添加收藏").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun anotherThreadBesideTheListDoesntKeepTheEditorOfTheOneBefore() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("主题 3")
            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
            compose.onNodeWithContentDescription("回复").performClick()
            waitFor("回复帖子")

            // The list made way for the editor; brought back, another thread opens from it.
            compose.onNodeWithContentDescription("展开列表").performClick()
            compose.onNodeWithText("主题 4").performClick()
            waitFor("内容 1")
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneAllHistoryOpensFromMeWithItsThreadsAndBackGoesToMeThenTheForum() {
        saveHistory("3000001", "看过的帖子")
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("我的").performClick()
            waitFor("看过的帖子")
            compose.onNodeWithText("全部浏览记录").performClick()
            tab("我的").assertIsSelected()
            compose.onNodeWithText("浏览记录").assertIsDisplayed()

            // The page and its search last through recreation.
            compose.onNode(hasSetTextAction()).performTextInput("看过")
            scenario.recreate()
            waitFor("看过的帖子")
            tab("我的").assertIsSelected()
            compose.onNode(hasSetTextAction() and hasText("看过")).assertExists()

            compose.onNodeWithText("看过的帖子").performClick()
            scenario.onActivity {
                val started = shadowOf(it).nextStartedActivity
                assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
                assertEquals("3000001", started.getStringExtra("tid"))
            }

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("最近看过").assertIsDisplayed()
            tab("我的").assertIsSelected()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
            compose.onNodeWithText("主题 3").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowMesRecentThreadsOpenBesideTheList() {
        saveHistory("3000001", "看过的帖子")
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("我的").performClick()
            waitFor("看过的帖子")
            compose.onNodeWithText("看过的帖子").performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }

            // Back closes the thread first, then goes to 论坛.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            tab("我的").assertIsSelected()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneSavedLoadsItsListsOnceAndOpensTheirThreads() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("收藏").performClick()
            waitFor("全部 · 71")
            compose.onNode(hasText("有提醒") and isToggleable()).performClick()
            waitFor("有提醒 · 5")
            // Both counts are known now, each from its own list.
            waitFor("全部 · 71")

            // The page and its list last through recreation, without loading again.
            val requests = server.requestCount
            scenario.recreate()
            waitFor("有提醒 · 5")
            tab("收藏").assertIsSelected()
            assertEquals(requests, server.requestCount)

            compose.onNodeWithText("主题 1").performClick()
            scenario.onActivity {
                val started = shadowOf(it).nextStartedActivity
                assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
                assertEquals("2586115", started.getStringExtra("tid"))
            }

            // Back to 论坛, and to 收藏 again: what it loaded shows, with no new request.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
            tab("收藏").performClick()
            waitFor("有提醒 · 5")
            assertEquals(requests, server.requestCount)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneMessagesShowsItsListsOpensAConversationAndWritesAMessage() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("消息").performClick()
            waitFor("user_1")
            compose.onNode(hasText("信息提醒") and isToggleable()).performClick()
            waitFor("回复了您的帖子")

            // The page and its list last through recreation.
            scenario.recreate()
            waitFor("回复了您的帖子")
            tab("消息").assertIsSelected()
            compose.onNode(hasText("信息提醒") and isToggleable()).assertIsOn()

            // A notice opens the post it is about in the thread screen.
            compose.onAllNodesWithText("回复了您的帖子", substring = true).onFirst().performClick()
            scenario.onActivity {
                val started = shadowOf(it).nextStartedActivity
                assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
                assertEquals(listOf("3000001", "50001"), listOf(started.getStringExtra("tid"), started.getStringExtra("pid")))
            }

            compose.onNode(hasText("短消息") and isToggleable()).performClick()
            waitFor("user_1")
            compose.onNode(hasText("user_1")).performClick()
            scenario.onActivity {
                val started = shadowOf(it).nextStartedActivity
                assertEquals(SmsActivity::class.java.name, started.component?.className)
                assertEquals("200001", started.getStringExtra(SmsActivity.ARG_UID))
            }

            // 写短消息's dialog is checked in MainScreenTest: under ActivityScenario this harness never sees a dialog
            // window settle.
            compose.onNodeWithContentDescription("写短消息").assertIsDisplayed()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowNewPostsOpenBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("新帖").performClick()
            waitFor("今日新帖")
            waitFor("主题 1")
            compose.onNodeWithText("主题 1").performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
            assertEquals("one request for the page", 1, requested.count { "srchfrom=86400" in it })

            // Back closes the thread, then goes to 论坛.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowANoticeOpensBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("消息").performClick()
            compose.onNode(hasText("信息提醒") and isToggleable()).performClick()
            waitFor("回复了您的帖子")
            compose.onAllNodesWithText("回复了您的帖子", substring = true).onFirst().performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
            compose.onNodeWithText("选择一个帖子").assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowANewThreadPostedFromHereOpensBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            scenario.onActivity {
                val session = MainScreenActivity::class.java.getDeclaredField("sessionId").apply { isAccessible = true }.get(it) as String
                it.postSender.events.send(postEvent(session, Constants.STATUS_SUCCESS, PostBean().apply { tid = "3000001"; subject = "新主题" }))
            }
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aThreadDeletedReloadsTheListOnlyIfTheForumDeletedIt() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            val lists = { requested.count { "forumdisplay.php" in it } }
            assertEquals(1, lists())
            val deleted = { PostBean().apply { tid = "3000001"; fid = settings.lastForumId; floor = 1; isDelete = true } }

            // The thread's page sent it, so it is another screen's.
            scenario.onActivity { it.postSender.events.send(postEvent("thread", Constants.STATUS_FAIL, deleted())) }
            compose.waitForIdle()
            assertEquals("the forum refused: nothing to reload", 1, lists())

            scenario.onActivity { it.postSender.events.send(postEvent("thread", Constants.STATUS_SUCCESS, deleted())) }
            compose.waitUntil(10_000) { lists() == 2 }
            scenario.recreate()
            waitFor("主题 3")
            assertEquals("once", 2, lists())
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aForumChosenFromAnotherPageShowsItsThreads() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("主题 3")
            tab("收藏").performClick()
            waitFor("全部 · 71")
            compose.onNodeWithContentDescription("论坛列表").performClick()
            val other = settings.forums.first { fid -> fid != settings.lastForumId }
            compose.onNode(hasText(HiUtils.getForumByFid(other)!!.name) and hasClickAction()).performClick()
            compose.waitForIdle()
            tab("论坛").assertIsSelected()
            waitFor("主题 3")
        }
    }

    private fun postEvent(session: String, status: Int, post: PostBean) = PostEvent().apply {
        mSessionId = session
        mStatus = status
        mPostResult = post
    }

    private fun signIn() {
        settings.username = "someone"
        settings.uid = "100001"
        // Logged in means the forum's auth cookie is held; the app's cookie store is private to its HTTP helper.
        val helper = SingletonEntryPoint.get().okHttpHelper()
        val store = helper.javaClass.getDeclaredField("mCookiestore").apply { isAccessible = true }.get(helper) as java.net.CookieStore
        store.add(java.net.URI.create(server.url("/").toString()), java.net.HttpCookie("cdb_auth", "test").apply { path = "/" })
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneMyPostsOpensFromMeOnItsTabAndSwitchesToMyReplies() {
        signIn()
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("我的").performClick()
            assertEquals("我的 asks the forum nothing", 0, requested.count { "my.php" in it })
            compose.onNodeWithText("我的帖子").performClick()
            waitFor("历史遗迹")
            compose.onNodeWithText("在我的帖子中搜索").assertIsDisplayed()
            tab("我的").assertIsSelected()
            assertEquals("one request for the page", 1, requested.count { "my.php?item=threads" in it })

            compose.onNode(hasText("我的回复") and isToggleable()).performClick()
            waitFor("回复 1")
            assertEquals("one request for the other list", 1, requested.count { "my.php?item=posts" in it })
            assertEquals(1, requested.count { "my.php?item=threads" in it })

            // The page and its tab last through recreation, without loading again.
            val requests = server.requestCount
            scenario.recreate()
            waitFor("回复 1")
            compose.onNode(hasText("我的回复") and isToggleable()).assertIsOn()
            assertEquals(requests, server.requestCount)

            // A reply opens its post.
            compose.onNodeWithText("主题 1").performClick()
            scenario.onActivity {
                val started = shadowOf(it).nextStartedActivity
                assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
                assertEquals("2980736", started.getStringExtra("tid"))
            }

            // Back closes the page, back to 我的, then to 论坛.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("最近看过").assertIsDisplayed()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab("论坛").assertIsSelected()
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneAnyBarDestinationClosesMyPostsAndTheMessagesPageHasTheNotices() {
        signIn()
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("我的").performClick()
            compose.onNodeWithText("我的回复").performClick()
            waitFor("回复 1")
            compose.onNode(hasText("我的回复") and isToggleable()).assertIsOn()
            tab("论坛").performClick()
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()

            // 信息提醒 is a tab of 消息 now, not a drawer item.
            tab("消息").performClick()
            compose.onNode(hasText("信息提醒") and isToggleable()).performClick()
            waitFor("回复了您的帖子")
            tab("消息").assertIsSelected()
            compose.onNode(hasText("信息提醒") and isToggleable()).assertIsOn()
            assertEquals(1, requested.count { "notice.php" in it })
            scenario.onActivity { assertNull("the old list screen is not used", shadowOf(it).nextStartedActivity) }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneTheSearchSendsOneRequestInGbkAndOpensAResult() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithText("在 Discovery 中搜索").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("手机")
            compose.onNode(hasSetTextAction()).performImeAction()
            waitFor("主题 1")
            val searches = requested.filter { "srchtype=title" in it }
            assertEquals("one request, when the search is sent", 1, searches.size)
            assertTrue("the words in GBK, in the forum shown", "srchtxt=%CA%D6%BB%FA" in searches[0] && "srchfid%5B0%5D=2" in searches[0])

            compose.onNodeWithText("主题 1").performClick()
            scenario.onActivity {
                val started = shadowOf(it).nextStartedActivity
                assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
                assertEquals("3419798", started.getStringExtra("tid"))
            }

            // Back closes the search, back to the forum's threads.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
            compose.onNodeWithText("在 Discovery 中搜索").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowAFullTextResultOpensItsPostBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithText("在 Discovery 中搜索").performClick()
            compose.onNode(hasText("全文") and isToggleable()).performClick()
            compose.onNodeWithText("只搜 Discovery").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("Android")
            compose.onNode(hasSetTextAction()).performImeAction()
            waitFor("主题 1")
            val search = requested.single { "srchtype=fulltext" in it }
            assertTrue("in all forums", "srchfid%5B0%5D=0" in search)

            // A full-text result names its post, not its thread; the post opens beside the list all the same.
            compose.onAllNodesWithText("主题 1", substring = false)[0].performClick()
            // The results already show the post's words, so wait for the post's page itself, then its floors.
            compose.waitUntil(10_000) { compose.waitForIdle(); requested.any { "gotopost.php" in it || "viewthread.php" in it } }
            waitFor("#1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
        }
    }
}
